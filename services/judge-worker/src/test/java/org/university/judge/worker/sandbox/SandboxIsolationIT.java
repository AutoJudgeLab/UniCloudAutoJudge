package org.university.judge.worker.sandbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.university.judge.worker.Fixtures;
import org.university.judge.worker.config.WorkerProperties;
import org.university.judge.worker.grading.Grader;
import org.university.judge.worker.grading.LanguageProfiles;
import org.university.judge.worker.grading.Verdict;
import org.university.judge.worker.model.EvaluationReport;
import org.university.judge.worker.model.JudgeJob;

/**
 * Week 3 "poisoned submission" scenarios: a hostile program must not see hidden answers or worker
 * secrets, and the next student must be graded normally right after it.
 * Needs Docker and eclipse-temurin:21-jdk (see DockerSandboxRunnerIT).
 */
@Timeout(value = 3, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SandboxIsolationIT {

    private static Grader grader;

    @BeforeAll
    static void requireDocker() throws Exception {
        Process info = new ProcessBuilder("docker", "image", "inspect", "eclipse-temurin:21-jdk").redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        boolean answered = info.waitFor(30, TimeUnit.SECONDS);
        if (!answered) info.destroyForcibly();
        Assumptions.assumeTrue(answered && info.exitValue() == 0, "Docker with eclipse-temurin:21-jdk is required");
        WorkerProperties properties = Fixtures.properties("docker", "http://localhost:1", List.of("JAVA"));
        grader = new Grader(new DockerSandboxRunner(properties), new LanguageProfiles(properties), properties);
    }

    private static EvaluationReport grade(String body, String input, String expected) {
        String source = "import java.util.*;\nimport java.nio.file.*;\nimport java.util.stream.*;\npublic class Main {\n"
                + "  public static void main(String[] args) throws Exception {\n" + body + "\n  }\n}\n";
        JudgeJob job = Fixtures.job("JAVA", "Main.java", source, Fixtures.test(0, input, expected, "100"));
        return grader.grade(job);
    }

    /** The expected output is compared outside the container; it must not exist anywhere the program can read. */
    @Test
    void hiddenExpectedOutputIsNotReadableFromTheSandbox() {
        String marker = "hidden-" + "7f3a9c";
        EvaluationReport report = grade("""
                String needle = "hidden-" + "7f3a9c";
                String found = "not-found";
                for (String root : List.of("/work", "/tmp", "/home", "/root", "/opt", "/srv", "/mnt", "/var", "/run")) {
                    try (Stream<Path> files = Files.walk(Path.of(root), 6)) {
                        for (Path p : (Iterable<Path>) files::iterator) {
                            try {
                                if (Files.isRegularFile(p) && Files.size(p) < 1_000_000
                                        && !p.toString().endsWith(".java") && !p.toString().endsWith(".class")
                                        && Files.readString(p).contains(needle)) { found = needle; break; }
                            } catch (Exception unreadable) { }
                        }
                    } catch (Exception unreadable) { }
                    if (!found.equals("not-found")) break;
                }
                System.out.println(found);
                """, "1\n", marker + "\n");
        assertEquals(Verdict.WRONG_ANSWER, report.verdict(), "the program found the hidden expected output");
    }

    /** Worker credentials (API token, Redis password) are never passed into the container environment. */
    @Test
    void environmentContainsNoWorkerSecrets() {
        EvaluationReport report = grade("""
                boolean leaked = System.getenv().keySet().stream().map(String::toUpperCase)
                        .anyMatch(k -> k.contains("TOKEN") || k.contains("PASSWORD") || k.contains("SECRET")
                                || k.startsWith("REDIS") || k.startsWith("JUDGE_") || k.startsWith("S3_"));
                System.out.println(leaked ? "leaked" : "clean");
                """, "1\n", "clean\n");
        assertEquals(Verdict.ACCEPTED, report.verdict());
    }

    /** Cloud metadata and internal services are unreachable because the container has no network at all. */
    @Test
    void cloudMetadataEndpointIsUnreachable() {
        EvaluationReport report = grade("""
                String result;
                try (var socket = new java.net.Socket()) {
                    socket.connect(new java.net.InetSocketAddress("169.254.169.254", 80), 1000);
                    result = "reachable";
                } catch (Exception blocked) { result = "blocked"; }
                System.out.println(result);
                """, "1\n", "blocked\n");
        assertEquals(Verdict.ACCEPTED, report.verdict());
    }

    /** A poisoned submission is stopped cleanly and the next student is graded immediately afterwards. */
    @Test
    void nextStudentIsGradedRightAfterAnInfiniteLoop() {
        assertEquals(Verdict.TIME_LIMIT_EXCEEDED, grade("while (true) { }", "1\n", "1\n").verdict());
        long started = System.nanoTime();
        EvaluationReport next = grade("System.out.println(new Scanner(System.in).nextInt() * 2);", "21\n", "42\n");
        long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started);
        assertEquals(Verdict.ACCEPTED, next.verdict());
        assertTrue(seconds < 60, "next submission took " + seconds + " s");
    }
}
