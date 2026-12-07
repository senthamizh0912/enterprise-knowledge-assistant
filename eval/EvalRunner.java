import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks every question in eval/questions.txt and checks the answers.
 * Run from the project root:  java eval/EvalRunner.java
 */
public class EvalRunner {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Pattern TOKEN =
            Pattern.compile("\"(?:accessToken|token)\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ANSWER =
            Pattern.compile("\"answer\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", Pattern.DOTALL);
    private static final Pattern SOURCES =
            Pattern.compile("\"sources\"\\s*:\\s*(\\[.*?\\])", Pattern.DOTALL);

    record Question(String id, String text, List<String> must, List<String> mustNot) {}

    public static void main(String[] args) throws Exception {
        String baseUrl = System.getenv().getOrDefault("EVAL_BASE_URL", "http://localhost:8080");
        String email = System.getenv("EVAL_EMAIL");
        String password = System.getenv("EVAL_PASSWORD");
        String documentId = System.getenv("EVAL_DOCUMENT_ID");
        if (email == null || password == null) {
            System.err.println("Set EVAL_EMAIL and EVAL_PASSWORD first (see the steps in the guide).");
            System.exit(1);
        }

        Path questionFile = Path.of(args.length > 0 ? args[0] : "eval/questions.txt");
        List<Question> questions = loadQuestions(questionFile);
        String only = System.getenv("EVAL_ONLY"); // optional: comma-separated question ids to run
        if (only != null && !only.isBlank()) {
            List<String> wanted = new ArrayList<>();
            for (String id : only.split(",")) {
                wanted.add(id.trim());
            }
            questions = questions.stream().filter(q -> wanted.contains(q.id())).toList();
        }
        String token = login(baseUrl, email, password);

        StringBuilder report = new StringBuilder();
        List<String> failed = new ArrayList<>();

        for (Question q : questions) {
            long started = System.currentTimeMillis();
            String body;
            try {
                body = ask(baseUrl, token, q.text(), documentId);
            } catch (Exception e) {
                body = "REQUEST FAILED: " + e.getMessage();
            }
            long took = System.currentTimeMillis() - started;

            String answer = extractAnswer(body);
            String normalized = normalize(answer);

            List<String> problems = new ArrayList<>();
            for (String item : q.must()) {
                if (!containsAny(normalized, item)) {
                    problems.add("missing: " + item);
                }
            }
            for (String item : q.mustNot()) {
                if (containsAny(normalized, item)) {
                    problems.add("should not contain: " + item);
                }
            }

            boolean ok = problems.isEmpty();
            if (!ok) {
                failed.add(q.id());
            }

            Matcher sources = SOURCES.matcher(body);
            String sourcesText = sources.find() ? sources.group(1).replaceAll("\\s+", " ") : "(none found)";

            String block = (ok ? "PASS  " : "FAIL  ") + q.id() + "  (" + took + " ms)\n"
                    + "  Q: " + q.text() + "\n"
                    + "  A: " + answer.replace("\n", "\n     ") + "\n"
                    + "  Sources: " + sourcesText + "\n"
                    + (ok ? "" : "  Problems: " + String.join("; ", problems) + "\n")
                    + "\n";
            System.out.print(block);
            report.append(block);

            Thread.sleep(Long.parseLong(System.getenv().getOrDefault("EVAL_PAUSE_MS", "2000")));  // be gentle with the app's rate limiter
        }

        String summary = "RESULT: " + (questions.size() - failed.size()) + " / " + questions.size()
                + " passed" + (failed.isEmpty() ? "" : "\nFailed: " + String.join(", ", failed));
        System.out.println(summary);
        report.append(summary).append("\n");

        Path resultsDir = Path.of("eval/results");
        Files.createDirectories(resultsDir);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path out = resultsDir.resolve("run-" + stamp + ".txt");
        Files.writeString(out, report.toString(), StandardCharsets.UTF_8);
        System.out.println("Saved to " + out);
    }

    private static String login(String baseUrl, String email, String password) throws Exception {
        String json = "{\"email\":\"" + jsonEscape(email) + "\",\"password\":\""
                + jsonEscape(password) + "\"}";
        HttpResponse<String> response = post(baseUrl + "/api/v1/auth/login", json, null, 30);
        Matcher m = TOKEN.matcher(response.body());
        if (response.statusCode() != 200 || !m.find()) {
            throw new IllegalStateException(
                    "Login failed (HTTP " + response.statusCode() + "): " + response.body());
        }
        return m.group(1);
    }

    private static String ask(String baseUrl, String token, String question, String documentId) throws Exception {
        String json = "{\"question\":\"" + jsonEscape(question) + "\""
                + (documentId == null || documentId.isBlank()
                ? "" : ",\"documentId\":\"" + jsonEscape(documentId) + "\"")
                + "}";
        for (int attempt = 1; attempt <= 3; attempt++) {
            HttpResponse<String> response = post(baseUrl + "/api/v1/chat", json, token, 180);
            if (response.statusCode() == 429) {
                Thread.sleep(30_000); // rate limited: wait and try again
                continue;
            }
            if (response.statusCode() != 200) {
                return "HTTP " + response.statusCode() + ": " + response.body();
            }
            return response.body();
        }
        return "HTTP 429: still rate limited after 3 attempts";
    }

    private static HttpResponse<String> post(String url, String json, String token, int timeoutSeconds)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static List<Question> loadQuestions(Path file) throws Exception {
        List<Question> list = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.replace("\uFEFF", "").trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length != 4) {
                throw new IllegalArgumentException(
                        "Bad line (need 4 parts separated by |): " + line);
            }
            list.add(new Question(parts[0].trim(), parts[1].trim(), items(parts[2]), items(parts[3])));
        }
        return list;
    }

    private static List<String> items(String field) {
        List<String> result = new ArrayList<>();
        for (String item : field.split(";")) {
            if (!item.isBlank()) {
                result.add(item.trim());
            }
        }
        return result;
    }

    // An item may list alternatives separated by "~". One match is enough.
    private static boolean containsAny(String normalizedAnswer, String alternatives) {
        for (String alternative : alternatives.split("~")) {
            String wanted = normalize(alternative);
            if (!wanted.isEmpty() && normalizedAnswer.contains(wanted)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT)
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2011', '-')
                .replace('\u2019', '\'')
                .replace("*", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String extractAnswer(String body) {
        Matcher m = ANSWER.matcher(body);
        return m.find() ? unescape(m.group(1)) : body;
    }

    private static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (i + 4 < s.length()) {
                            out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        }
                    }
                    default -> out.append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}