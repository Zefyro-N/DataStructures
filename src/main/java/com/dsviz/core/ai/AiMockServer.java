/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * 本地 mock 服务（TASK-0010 §四-6、TASK-0011 §七）：让验收在没有真实 key 的情况下也能覆盖
 * 连接成功 / 401 / 404 / 5xx / 超时 / 取消，以及<b>适配两阶段的各种坏回答</b>。
 *
 * <p>用 JDK 自带的 {@code com.sun.net.httpserver}，<b>零依赖</b>。
 *
 * <p>用法：{@code --ai-mock=<port>} 起服务；把设置里的服务地址填
 * {@code http://127.0.0.1:<port>} 即可。行为由密钥前缀控制：
 *
 * <table>
 *   <caption>场景</caption>
 *   <tr><th>密钥前缀</th><th>行为</th></tr>
 *   <tr><td>{@code mock401…}</td><td>401</td></tr>
 *   <tr><td>{@code mock404…}</td><td>404</td></tr>
 *   <tr><td>{@code mock500…}</td><td>500</td></tr>
 *   <tr><td>{@code mockslow…}</td><td>延迟 10 秒</td></tr>
 *   <tr><td>{@code mockadapt-ok}</td><td>适配返回可编译的代码，自审 pass</td></tr>
 *   <tr><td>{@code mockadapt-badjson}</td><td>code 是数字（G1 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-bare}</td><td>裸文本（G1 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-truncated}</td><td>finish_reason=length（G0 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-badsyntax}</td><td>语法错的代码（G2 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-loop}</td><td>死循环（G3 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-algchange}</td><td>changes 里动了 if 行（G6 拦截）</td></tr>
 *   <tr><td>{@code mockadapt-reviewfail}</td><td>自审永远 pass=false（验证只重生成 1 轮）</td></tr>
 *   <tr><td>其它</td><td>200 + 固定的四段解释</td></tr>
 * </table>
 */
public final class AiMockServer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpServer server;
    /** 收到的请求数（验收要证明"①档保护时一个请求都没发"）。 */
    private final java.util.concurrent.atomic.AtomicInteger hits =
            new java.util.concurrent.atomic.AtomicInteger();
    /** 每种任务的请求次数（adapt / review）。 */
    private final java.util.concurrent.atomic.AtomicInteger adaptHits =
            new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger reviewHits =
            new java.util.concurrent.atomic.AtomicInteger();

    private AiMockServer(HttpServer server) {
        this.server = server;
    }

    public static AiMockServer start(int port) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        AiMockServer mock = new AiMockServer(s);
        s.createContext("/", mock::handle);
        s.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
        s.start();
        return mock;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** 收到的总请求数。 */
    public int hits() {
        return hits.get();
    }

    public int adaptHits() {
        return adaptHits.get();
    }

    public int reviewHits() {
        return reviewHits.get();
    }

    public void resetCounters() {
        hits.set(0);
        adaptHits.set(0);
        reviewHits.set(0);
    }

    public void stop() {
        server.stop(0);
    }

    private void handle(HttpExchange ex) throws IOException {
        hits.incrementAndGet();
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        String key = auth == null ? "" : auth.replace("Bearer", "").trim();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        if (key.startsWith("mock401")) {
            send(ex, 401, "{\"error\":{\"message\":\"invalid api key\"}}");
            return;
        }
        if (key.startsWith("mock404")) {
            send(ex, 404, "{\"error\":{\"message\":\"model not found\"}}");
            return;
        }
        if (key.startsWith("mock500")) {
            send(ex, 500, "{\"error\":{\"message\":\"internal\"}}");
            return;
        }
        if (key.startsWith("mockslow")) {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        String scenario = key.startsWith("mockadapt-")
                ? key.substring("mockadapt-".length())
                : "";

        // 自审请求（第二段）
        if (body.contains(Prompt.REVIEW_MARK)) {
            reviewHits.incrementAndGet();
            boolean pass = !"reviewfail".equals(scenario);
            ObjectNode n = MAPPER.createObjectNode();
            n.put("pass", pass);
            ArrayNode problems = n.putArray("problems");
            if (!pass) {
                problems.add("改写的代码动了循环边界（i <= n 变成 i < n），算法被改变");
            }
            send(ex, 200, chat(n.toString(), "stop"));
            return;
        }

        // 适配请求（第一段）
        if (body.contains(Prompt.ADAPT_MARK)) {
            adaptHits.incrementAndGet();
            send(ex, 200, adaptResponse(scenario));
            return;
        }

        // 解释请求（TASK-0010）
        send(ex, 200, chat("原因：这里是 mock 服务返回的固定回答。\\n位置：第 1 行。\\n"
                + "改法：把示例当作连接正常即可。\\n依据：本工具不支持清单里的东西不会被建议。", "stop"));
    }

    /** 适配第一段的应答。 */
    private String adaptResponse(String scenario) {
        switch (scenario) {
            case "badjson":
                return chat("{\"code\": 123, \"changes\": []}", "stop");
            case "bare":
                return chat("下面是改好的代码：\nint main() { return 0; }", "stop");
            case "truncated":
                return chat("{\"code\": \"int main() {\\n    int a[100];\\n    int i;\\n",
                        "length");
            case "badsyntax":
                return chat(adapt("int main() {\n    int x = ;\n    printf(\"%d\", x);\n"
                        + "    return 0;\n}\n", "    int a[n];", "    int a[100];",
                        "VLA 改成常量长度"), "stop");
            case "loop":
                return chat(adapt("int main() {\n    int i = 0;\n    while (1) i++;\n"
                        + "    return 0;\n}\n", "    int a[n];", "    int a[100];",
                        "VLA 改成常量长度"), "stop");
            case "algchange":
                return chat(adapt("int main() {\n    int n = 3; int i; int a[100];\n"
                        + "    for (i = 0; i < n; i++) a[i] = i + 1;\n"
                        + "    printf(\"%d\", a[2]);\n    return 0;\n}\n",
                        "    for (i = 0; i <= n; i++) a[i] = i + 1;",
                        "    for (i = 0; i < n; i++) a[i] = i + 1;",
                        "看起来更整齐"), "stop");
            case "ok":
            case "reviewfail":
            default:
                return chat(adapt(OK_CODE, "    int a[n];", "    int a[100];",
                        "int a[n] 是变长数组（VLA），本工具不支持；改成常量长度 100，"
                                + "循环边界 n 保持不变"), "stop");
        }
    }

    /** mock 用的"改好之后"的代码：可编译、可运行、输出 3。 */
    private static final String OK_CODE = """
            int main() {
                int n = 3; int i;
                int a[100];
                for (i = 0; i < n; i++) a[i] = i + 1;
                printf("%d", a[2]);
                return 0;
            }
            """;

    private String adapt(String code, String before, String after, String why) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("code", code);
        ObjectNode change = root.putArray("changes").addObject();
        change.put("line", 4);
        change.put("before", before);
        change.put("after", after);
        change.put("why", why);
        return root.toString();
    }

    /** 包装成 OpenAI 兼容的 chat/completions 应答。 */
    private static String chat(String content, String finishReason) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("model", "mock-model");
        ObjectNode choice = root.putArray("choices").addObject();
        choice.put("finish_reason", finishReason);
        ObjectNode msg = choice.putObject("message");
        msg.put("role", "assistant");
        msg.put("content", content);
        return root.toString();
    }

    private static void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
