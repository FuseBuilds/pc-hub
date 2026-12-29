import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Streams the phone's screen to a local web page and sends touches back, using scrcpy's phone-side server. */
public class PhoneView {
    static final String ADB = env("ADB", "D:/dev/tools/platform-tools/platform-tools/adb.exe");
    static final Path SCRCPY = Path.of(env("SCRCPY_DIR", "D:/dev/tools/scrcpy/scrcpy-win64-v5.1"));
    static final String REMOTE_JAR = "/data/local/tmp/pc-hub-phone-view.jar";
    static final Path PAGE = Path.of("tools/phone-view/index.html");
    static int port;
    static volatile Session current;

    public static void main(String[] args) throws Exception {
        port = args.length > 0 ? Integer.parseInt(args[0]) : 8787;
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", PhoneView::handle);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { Session s = current; if (s != null) s.close(); }));
        server.start();
        System.out.println("Phone view: http://localhost:" + port);
    }

    static void handle(HttpExchange x) throws IOException {
        try (x) {
            // Other websites must not be able to see or control the phone through this server.
            String host = x.getRequestHeaders().getFirst("Host");
            String origin = x.getRequestHeaders().getFirst("Origin");
            Set<String> hosts = Set.of("localhost:" + port, "127.0.0.1:" + port);
            boolean ownPage = hosts.contains(host) && (origin == null || origin.equals("http://" + host));
            String request = x.getRequestMethod() + " " + x.getRequestURI().getPath();
            boolean fromScript = "1".equals(x.getRequestHeaders().getFirst("X-Phone-View"));
            if (!ownPage || (!request.equals("GET /") && !fromScript)) { reply(x, 403, "Forbidden"); return; }
            switch (request) {
                case "GET /" -> {
                    x.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                    x.getResponseHeaders().set("X-Frame-Options", "DENY");
                    x.getResponseHeaders().set("Cache-Control", "no-store");
                    byte[] page = Files.readAllBytes(PAGE);
                    x.sendResponseHeaders(200, page.length);
                    x.getResponseBody().write(page);
                }
                case "GET /video" -> video(x);
                case "GET /state" -> {
                    String state;
                    try { state = adb("shell", "dumpsys power").contains("mWakefulness=Awake") ? "awake" : "asleep"; }
                    catch (Exception e) { state = "unknown"; }
                    reply(x, 200, state);
                }
                case "POST /control" -> {
                    byte[] message = x.getRequestBody().readNBytes(65536);
                    Session s = current;
                    if (s == null) { reply(x, 409, "Not connected"); return; }
                    s.send(message);
                    x.sendResponseHeaders(204, -1);
                }
                default -> reply(x, 404, "Not found");
            }
        }
    }

    static synchronized Session open() throws Exception {
        if (current != null) current.close();
        current = null;
        return current = new Session();
    }

    static void video(HttpExchange x) throws IOException {
        Session s;
        try {
            s = open();
        } catch (Exception e) {
            System.out.println("Could not connect: " + e.getMessage());
            reply(x, 503, String.valueOf(e.getMessage()));
            return;
        }
        try {
            x.getResponseHeaders().set("Content-Type", "application/octet-stream");
            x.getResponseHeaders().set("Cache-Control", "no-store");
            x.sendResponseHeaders(200, 0);
            OutputStream out = x.getResponseBody();
            InputStream in = s.video.getInputStream();
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) { out.write(buffer, 0, n); out.flush(); }
        } catch (IOException e) {
            System.out.println("Viewer disconnected: " + e.getMessage());
        } finally {
            s.close();
        }
    }

    static void reply(HttpExchange x, int status, String text) throws IOException {
        byte[] body = text.getBytes("UTF-8");
        x.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        x.sendResponseHeaders(status, body.length);
        x.getResponseBody().write(body);
    }

    static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    static String adb(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of(ADB));
        command.addAll(List.of(args));
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes()).trim();
        if (p.waitFor() != 0) throw new IOException(output);
        return output;
    }

    static class Session {
        final Process server;
        final String forward;
        Socket video, control;

        Session() throws Exception {
            String id = String.format("%08x", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
            adb("push", SCRCPY.resolve("scrcpy-server").toString(), REMOTE_JAR);
            String version = SCRCPY.getFileName().toString().replaceFirst(".*-v", "");
            forward = adb("forward", "tcp:0", "localabstract:scrcpy_" + id);
            server = new ProcessBuilder(ADB, "shell", "CLASSPATH=" + REMOTE_JAR, "app_process", "/",
                "com.genymobile.scrcpy.Server", version, "scid=" + id, "tunnel_forward=true", "audio=false",
                "control=true", "cleanup=false", "clipboard_autosync=false", "max_size=1280", "max_fps=30",
                "video_bit_rate=4000000", "raw_stream=true", "send_dummy_byte=true", "send_frame_meta=true")
                .redirectErrorStream(true).start();
            thread(() -> {
                try (BufferedReader r = server.inputReader()) {
                    for (String line; (line = r.readLine()) != null; ) System.out.println("phone: " + line);
                } catch (IOException ignored) { }
            });
            try {
                // adb accepts connections before the phone is listening, so wait for the first byte.
                for (int i = 0; i < 50 && video == null; i++) {
                    Socket s = connect();
                    if (s.getInputStream().read() >= 0) video = s;
                    else { s.close(); Thread.sleep(100); }
                }
                if (video == null) throw new IOException("The phone did not start streaming.");
                control = connect();
                InputStream replies = control.getInputStream();
                thread(() -> { try { replies.transferTo(OutputStream.nullOutputStream()); } catch (IOException ignored) { } });
            } catch (Exception e) { close(); throw e; }
        }

        Socket connect() throws IOException {
            Socket s = new Socket("127.0.0.1", Integer.parseInt(forward));
            s.setTcpNoDelay(true);
            return s;
        }

        synchronized void send(byte[] message) throws IOException {
            control.getOutputStream().write(message);
            control.getOutputStream().flush();
        }

        void close() {
            for (Socket s : new Socket[] {video, control}) if (s != null) try { s.close(); } catch (IOException ignored) { }
            server.destroy();
            try { adb("forward", "--remove", "tcp:" + forward); } catch (Exception ignored) { }
        }
    }

    static void thread(Runnable r) {
        Thread t = new Thread(r);
        t.setDaemon(true);
        t.start();
    }
}
