/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * 本地 mock 服务（TASK-0010 §四-6）：让验收在没有真实 key 的情况下也能覆盖
 * 连接成功 / 401 / 404 / 5xx / 超时 / 取消。
 *
 * <p>用 JDK 自带的 {@code com.sun.net.httpserver}，<b>零依赖</b>。
 *
 * <p>用法：{@code --ai-mock=<port>} 起服务；把设置里的服务地址填
 * {@code http://127.0.0.1:<port>} 即可。行为由密钥前缀控制：
 * <ul>
 *   <li>{@code mock401…} → 401</li>
 *   <li>{@code mock404…} → 404</li>
 *   <li>{@code mock500…} → 500</li>
 *   <li>{@code mockslow…} → 延迟 10 秒再返回（测超时/取消）</li>
 *   <li>其它 → 200 + 固定的四段回答</li>
 * </ul>
 */
public final class AiMockServer {

    private final HttpServer server;

    private AiMockServer(HttpServer server) {
        this.server = server;
    }

    public static AiMockServer start(int port) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        s.createContext("/", AiMockServer::handle);
        s.setExecutor(null);
        s.start();
        return new AiMockServer(s);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
    }

    private static void handle(HttpExchange ex) throws IOException {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        String key = auth == null ? "" : auth.replace("Bearer", "").trim();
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
        String body = ex.getRequestURI().getPath().endsWith("/models")
                ? "{\"data\":[{\"id\":\"mock-model\"}]}"
                : "{\"model\":\"mock-model\",\"choices\":[{\"message\":{\"role\":\"assistant\","
                + "\"content\":\"原因：这里是 mock 服务返回的固定回答。\\n位置：第 1 行。\\n"
                + "改法：把示例当作连接正常即可。\\n依据：本工具不支持清单里的东西不会被建议。\"}}]}";
        send(ex, 200, body);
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
