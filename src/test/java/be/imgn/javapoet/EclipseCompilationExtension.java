package be.imgn.javapoet;

import org.junit.jupiter.api.extension.*;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A Junit 5 {@link Extension} that extends a test suite such that an instance of {@link Elements}
 * and {@link Types} are available through parameter injection during execution.
 *
 * <p>To use this extension, request it with {@link ExtendWith} and add the required parameters:
 *
 * <pre>
 * {@code @ExtendWith}(EclipseCompilationExtension.class)
 * class CompilerTest {
 *   {@code @Test} void testElements({@link Elements} elements, {@link Types} types) {
 *     // Any methods of the supplied utility classes can now be accessed.
 *   }
 * }
 * </pre>
 *
 * @author David van Leusen
 */
public class EclipseCompilationExtension implements BeforeAllCallback, BeforeEachCallback,
        AfterAllCallback, AfterEachCallback, ParameterResolver {
    private static final JavaFileObject DUMMY = new SimpleJavaFileObject(
            URI.create("string:///Dummy.java"), JavaFileObject.Kind.SOURCE) {
        @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return "final class Dummy {}";
        }
    };
    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(EclipseCompilationExtension.class);

    private static final Executor DEFAULT_COMPILER_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "async-compiler");
        t.setDaemon(true);
        return t;
    });

    private static final Map<Class<?>, Function<ProcessingEnvironment, ?>> SUPPORTED_PARAMETERS =
            Map.of(
                    Elements.class,
                    (Function<ProcessingEnvironment, ?>) ProcessingEnvironment::getElementUtils,
                    Types.class,
                    ProcessingEnvironment::getTypeUtils
            );

    private final Executor compilerExecutor;

    /**
     * Construct an instance of the extension using the default executor.
     * The executor is configured to allow the JVM to exit while it is in use, preventing any potential livelocks.
     *
     * @return the extension
     */
    public static EclipseCompilationExtension create() {
        return new EclipseCompilationExtension();
    }

    /**
     * Construct an instance of the extension using a user-supplied executor to execute the compiler.
     * <p>
     * The provided executor should be independent of the executor running the tests since it is required to block as a
     * part of its implementation.
     *
     * @param compilerExecutor The executor on which to execute the compiler
     * @return the extension
     */
    public static EclipseCompilationExtension createWithExecutor(Executor compilerExecutor) {
        return new EclipseCompilationExtension(compilerExecutor);
    }

    private EclipseCompilationExtension(Executor compilerExecutor) {
        this.compilerExecutor = compilerExecutor;
    }

    private EclipseCompilationExtension() {
        this(DEFAULT_COMPILER_EXECUTOR);
    }

    private void setupState(ExtensionContext context) throws InterruptedException  {
        final CompilerState state = context.getStore(NAMESPACE).getOrComputeIfAbsent(
                CompilerState.class,
                ignored -> new CompilerState(this.compilerExecutor, context.getUniqueId()),
                CompilerState.class
        );

        if (!(state.prepareForTests())) throw new IllegalStateException(String.valueOf(state));
    }

    private void teardownState(ExtensionContext context) throws ExecutionException, InterruptedException  {
        final CompilerState state = Objects.requireNonNull(context.getStore(NAMESPACE).get(
                CompilerState.class,
                CompilerState.class
        ));

        state.terminateIfOwner(context.getUniqueId()).ifPresent(result ->
                {
                    if (!(Boolean.TRUE.equals(result)))
                        throw new IllegalStateException(String.valueOf(result));
                }
        );
    }

    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        this.setupState(context);
    }

    @Override
    public void beforeEach(ExtensionContext context) throws Exception {
        this.setupState(context);
    }

    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        this.teardownState(context);
    }

    @Override
    public void afterAll(ExtensionContext context) throws Exception {
        this.teardownState(context);
    }

    @Override
    public boolean supportsParameter(
            ParameterContext parameterContext,
            ExtensionContext extensionContext
    ) throws ParameterResolutionException {
        final Class<?> parameterType = parameterContext.getParameter().getType();
        return SUPPORTED_PARAMETERS.containsKey(parameterType);
    }

    @Override
    public Object resolveParameter(
            ParameterContext parameterContext,
            ExtensionContext extensionContext
    ) throws ParameterResolutionException {
        final CompilerState state = extensionContext.getStore(NAMESPACE).get(
                CompilerState.class,
                CompilerState.class
        );

        if (!(state != null)) throw new IllegalStateException("CompilerState not initialized");

        return SUPPORTED_PARAMETERS.getOrDefault(
                parameterContext.getParameter().getType(),
                ignored -> {
                    throw new ParameterResolutionException("Unknown parameter type");
                }
        ).apply(state.getProcessingEnvironment());
    }

    static final class CompilerState implements ExtensionContext.Store.CloseableResource {
        private final AtomicReference<ProcessingEnvironment> sharedState;
        private final Phaser syncBarrier;
        private final CompletableFuture<Boolean> result;
        private final String creatorUid;

        CompilerState(Executor compilerExecutor, String creatorUid) {
            this.creatorUid = creatorUid;
            this.sharedState = new AtomicReference<>(null);
            this.syncBarrier = new Phaser(2) {
                @Override
                protected boolean onAdvance(int phase, int parties) {
                    // Terminate the phaser once all parties have deregistered
                    return parties == 0;
                }
            };
            this.result = CompletableFuture.completedFuture(DUMMY).thenApplyAsync(
                    new EvaluatingProcessor(syncBarrier, sharedState),
                    compilerExecutor
            );
        }

        ProcessingEnvironment getProcessingEnvironment() throws ParameterResolutionException {
            // Only while the phaser is in phase 1 should the ProcessingEnvironment be valid.
            if (this.syncBarrier.getPhase() != 1) {
                throw new ParameterResolutionException(this.toString());
            }

            final ProcessingEnvironment processingEnvironment = this.sharedState.get();
            if (processingEnvironment != null) {
                return processingEnvironment;
            } else {
                throw new ParameterResolutionException(
                        String.format("ProcessingEnvironment was not initialized: %s", this)
                );
            }
        }

        boolean prepareForTests() throws InterruptedException {
            switch (this.syncBarrier.getPhase()) {
                case 0: // Compiler has been started, but might not yet be initialized
                    return checkNotTerminated(this.syncBarrier.arriveAndAwaitAdvance());
                case 1: // Compiler has been initialized, ready for tests
                    return true;
                default:
                    throw new IllegalStateException(this.toString());
            }
        }

        // Guarded to match the context that initialized the extension
        Optional<Boolean> terminateIfOwner(String currentUid)
                throws InterruptedException, ExecutionException {
            if (this.creatorUid.equals(currentUid)) {
                return Optional.of(allowTermination());
            } else {
                return Optional.empty();
            }
        }

        Boolean allowTermination() throws InterruptedException, ExecutionException {
            if (this.syncBarrier.getPhase() == 1) {
                if (!(this.syncBarrier.arriveAndDeregister() == 1))
                    throw new IllegalStateException(String.valueOf(this));
            } else if (!this.syncBarrier.isTerminated()) {
                throw new IllegalStateException(this.toString());
            }

            try {
                final Boolean result = this.result.get(1, TimeUnit.SECONDS);
                if (!(this.syncBarrier.isTerminated()))
                    throw new IllegalStateException(String.valueOf(this));
                return result;
            } catch (TimeoutException e) {
                // This really should never happen, since the 'syncBarrier' is the only thing the
                //   processor blocks on, deregistering at this point should allow the processor
                //   to run until it finishes.
                throw new AssertionError("Timed out waiting for the compiler to finish");
            }
        }

        private boolean checkNotTerminated(int phaseNumber) throws InterruptedException {
            if (phaseNumber < 0) {
                // Phaser has terminated unexpectedly, throw exception based on result.

                try {
                    // 'Successful' result
                    final Boolean result = this.result.get(5, TimeUnit.SECONDS);
                    throw new IllegalStateException(
                            String.format("Anomalous compilation result: %s", result)
                    );
                } catch (ExecutionException e) {
                    // Exception in the compiler
                    throw new IllegalStateException("Exception during annotation processing", e.getCause());
                } catch (TimeoutException e) {
                    // This really should never happen, since the 'syncBarrier' is the only thing the
                    //   processor blocks on, termination should mean it runs until it finished,
                    //   resolving 'result'
                    throw new AssertionError("Timed out waiting for the cause of termination");
                }
            }

            return true;
        }

        @Override
        public void close() {
            if (!this.syncBarrier.isTerminated()) {
                // If the owning ExtensionContext.Store is closed, ensure the compilation terminates as well
                this.syncBarrier.forceTermination();

                fail("Mismatched setup/teardown.");
            }
        }

        @Override
        public String toString() {
            return "CompilerState{" +
                    "sharedState=" + sharedState +
                    ", syncBarrier=" + syncBarrier +
                    ", result=" + result +
                    ", creatorUid=" + creatorUid +
                    '}';
        }
    }

    static final class EvaluatingProcessor extends AbstractProcessor
            implements Function<JavaFileObject, Boolean> {
        private final Phaser syncBarrier;
        private final AtomicReference<ProcessingEnvironment> sharedState;

        EvaluatingProcessor(
                Phaser syncBarrier,
                AtomicReference<ProcessingEnvironment> sharedState
        ) {
            this.syncBarrier = syncBarrier;
            this.sharedState = sharedState;
        }

        @Override
        public SourceVersion getSupportedSourceVersion() {
            return SourceVersion.latest();
        }

        @Override
        public Set<String> getSupportedAnnotationTypes() {
            return Set.of("*");
        }

        @Override
        public synchronized void init(ProcessingEnvironment processingEnvironment) {
            super.init(processingEnvironment);

            // Share the processing environment
            if (!(sharedState.compareAndSet(null, processingEnvironment)))
                throw new IllegalStateException(
                        "Shared ProcessingEnvironment was already initialized");
        }

        @Override
        public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
            if (roundEnv.processingOver()) {
                // Synchronize on the beginning of the test run
                syncBarrier.arriveAndAwaitAdvance();

                // Now wait until testing is over
                syncBarrier.awaitAdvance(syncBarrier.arriveAndDeregister());

                // Clean up the shared state
                sharedState.lazySet(null);
            }
            return false;
        }

        @Override
        public Boolean apply(JavaFileObject inputObject) {
            try {
                JavaCompiler compiler = new org.eclipse.jdt.internal.compiler.tool.EclipseCompiler();
                DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
                StandardJavaFileManager fileManager = compiler.getStandardFileManager(
                        diagnostics, Locale.getDefault(), StandardCharsets.UTF_8);
                JavaCompiler.CompilationTask task = compiler.getTask(
                        null, fileManager, diagnostics, Set.of(),
                        Set.of(EclipseCompilationExtension.class.getCanonicalName()),
                        Set.of());
                task.setProcessors(List.of(this));
                return task.call();
            } finally {
                syncBarrier.forceTermination();
            }
        }
    }
}
