package io.github.hwanggwiman.newsaggregator.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 테스트용 HTTP 서버. JDK 내장 HttpServer라 추가 의존성이 없다.
 * 실제로 HTTP 통신을 하므로 타임아웃, 리다이렉트, 크기 제한까지 진짜로 검증할 수 있다.
 */
public final class TestHttpServer implements AutoCloseable {

    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final AtomicInteger requestCount = new AtomicInteger();

    public TestHttpServer() {
        try {
            // 포트 0: 비어 있는 포트를 OS가 골라 준다. (테스트끼리 포트가 겹치지 않음)
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // 느린 응답을 흉내 내는 핸들러가 다른 요청을 막지 않도록 스레드 풀을 쓴다.
        server.setExecutor(executor);
        server.start();
    }

    public TestHttpServer handle(String path, HttpHandler handler) {
        server.createContext(path, exchange -> {
            requestCount.incrementAndGet();
            handler.handle(exchange);
        });
        return this;
    }

    /** 등록한 경로들이 받은 요청 수. "요청이 나가지 않았음"을 확인하는 데 쓴다. */
    public int requestCount() {
        return requestCount.get();
    }

    /** path에 고정 응답을 등록한다. */
    public TestHttpServer respond(String path, int status, String contentType, byte[] body) {
        return handle(path, exchange -> send(exchange, status, contentType, body));
    }

    /** classpath의 파일을 응답으로 등록한다. */
    public TestHttpServer respondWithResource(String path, String contentType, String resource) {
        return respond(path, 200, contentType, readResource(resource));
    }

    public String url(String path) {
        return "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + path;
    }

    public static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        if (contentType != null) {
            exchange.getResponseHeaders().set("Content-Type", contentType);
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    public static byte[] readResource(String resource) {
        try (InputStream in = TestHttpServer.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("리소스 없음: " + resource);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
