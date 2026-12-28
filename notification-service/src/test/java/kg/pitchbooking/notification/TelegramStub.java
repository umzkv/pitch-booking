package kg.pitchbooking.notification;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/** Local HTTP server in place of api.telegram.org. */
class TelegramStub {

    record Request(String path, String body) {
    }

    private final HttpServer server;
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Queue<Integer> failures = new ConcurrentLinkedQueue<>();
    private volatile int defaultStatus = 200;

    TelegramStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Request(exchange.getRequestURI().getPath(), body));
            Integer failure = failures.poll();
            exchange.sendResponseHeaders(failure == null ? defaultStatus : failure, -1);
            exchange.close();
        });
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        requests.clear();
        failures.clear();
        defaultStatus = 200;
    }

    void failNext(Integer... statuses) {
        failures.addAll(List.of(statuses));
    }

    void failAlways(int status) {
        defaultStatus = status;
    }

    List<Request> requests() {
        return requests;
    }

    void stop() {
        server.stop(0);
    }
}
