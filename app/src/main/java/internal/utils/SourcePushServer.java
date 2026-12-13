package internal.utils;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.Locale;

public final class SourcePushServer {
    public interface Listener {
        void onSourceReceived(String url);
    }

    private static final int MAX_HEADER_BYTES = 8192;
    private static final int MAX_BODY_BYTES = 8192;

    private final String title;
    private final String hint;
    private final String submitLabel;
    private final String successMessage;
    private final String currentUrl;
    private final Listener listener;

    private ServerSocket serverSocket;
    private volatile boolean running;

    public SourcePushServer(String title, String hint, String submitLabel, String successMessage,
            String currentUrl, Listener listener) {
        this.title = title;
        this.hint = hint;
        this.submitLabel = submitLabel;
        this.successMessage = successMessage;
        this.currentUrl = currentUrl != null ? currentUrl : "";
        this.listener = listener;
    }

    public String start() {
        String ip = findLocalIpv4();
        if (ip == null) return null;
        try {
            serverSocket = new ServerSocket(0);
            String url = "http://" + ip + ":" + serverSocket.getLocalPort();
            running = true;
            Thread thread = new Thread(this::acceptLoop, "TeleveSourcePush");
            thread.setDaemon(true);
            thread.start();
            return url;
        } catch (IOException e) {
            stop();
            return null;
        }
    }

    public void stop() {
        running = false;
        ServerSocket socket = serverSocket;
        serverSocket = null;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void acceptLoop() {
        while (running) {
            ServerSocket server = serverSocket;
            if (server == null || server.isClosed()) break;
            try {
                Socket client = server.accept();
                Thread worker = new Thread(() -> {
                    try (Socket socket = client) {
                        socket.setSoTimeout(5000);
                        handleClient(socket);
                    } catch (IOException ignored) {
                    }
                }, "TeleveSourcePushClient");
                worker.setDaemon(true);
                worker.start();
            } catch (IOException ignored) {
                if (!running) break;
            }
        }
    }

    private void handleClient(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isEmpty()) return;

        int contentLength = 0;
        int headerBytes = requestLine.length();
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            headerBytes += line.length();
            if (headerBytes > MAX_HEADER_BYTES) break;
            if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                try {
                    contentLength = Integer.parseInt(line.substring(15).trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }

        OutputStream out = client.getOutputStream();
        if (requestLine.startsWith("GET /favicon.ico")) {
            out.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            return;
        }
        if (requestLine.startsWith("POST ")) {
            int toRead = Math.min(Math.max(0, contentLength), MAX_BODY_BYTES);
            byte[] body = readExact(in, toRead);
            String pushed = extractFormValue(new String(body, StandardCharsets.UTF_8), "url");
            if (pushed != null) {
                String clean = pushed.trim();
                writeHtml(out, buildPage(clean.isEmpty() ? hint : clean, successMessage));
                if (listener != null) listener.onSourceReceived(clean);
                return;
            }
        }
        writeHtml(out, buildPage(currentUrl, null));
    }

    static String extractFormValue(String body, String key) {
        if (body == null || body.isEmpty()) return null;
        String[] pairs = body.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = decodeForm(pair.substring(0, eq));
            if (key.equals(k)) return decodeForm(pair.substring(eq + 1));
        }
        return null;
    }

    private static String decodeForm(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    private String buildPage(String value, String status) {
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><html><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("<title>").append(escapeHtml(title)).append("</title>")
                .append("<style>body{font-family:system-ui,-apple-system,sans-serif;background:#121212;color:#eee;margin:0;padding:24px}")
                .append("main{max-width:480px;margin:10vh auto 0}h1{font-size:20px;margin:0 0 16px}")
                .append("input{width:100%;box-sizing:border-box;padding:12px;font-size:16px;border-radius:8px;border:1px solid #444;background:#1e1e1e;color:#fff}")
                .append("button{margin-top:12px;width:100%;padding:12px;font-size:16px;border:0;border-radius:8px;background:#2979ff;color:#fff;font-weight:600}")
                .append("p{margin-top:14px;color:#81c784;font-size:14px}</style></head><body><main><h1>")
                .append(escapeHtml(title))
                .append("</h1><form method=\"post\" action=\"/\"><input name=\"url\" type=\"text\" inputmode=\"url\" autocomplete=\"off\" placeholder=\"")
                .append(escapeHtml(hint)).append("\" value=\"").append(escapeHtml(value))
                .append("\"><button type=\"submit\">").append(escapeHtml(submitLabel))
                .append("</button></form>");
        if (status != null) html.append("<p>").append(escapeHtml(status)).append("</p>");
        html.append("</main></body></html>");
        return html.toString();
    }

    private static String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void writeHtml(OutputStream out, String html) throws IOException {
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
            if (buf.size() >= MAX_HEADER_BYTES) break;
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(data, offset, length - offset);
            if (n < 0) break;
            offset += n;
        }
        if (offset == length) return data;
        byte[] truncated = new byte[offset];
        System.arraycopy(data, 0, truncated, 0, offset);
        return truncated;
    }

    public static String findLocalIpv4() {
        String siteLocal = null;
        String fallback = null;
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                String name = ni.getName();
                boolean preferred = name != null && (name.startsWith("wlan") || name.startsWith("eth"));
                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (!(addr instanceof Inet4Address) || addr.isLoopbackAddress() || addr.isLinkLocalAddress()) continue;
                    String host = addr.getHostAddress();
                    if (addr.isSiteLocalAddress()) {
                        if (preferred) return host;
                        if (siteLocal == null) siteLocal = host;
                    } else if (fallback == null) {
                        fallback = host;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return siteLocal != null ? siteLocal : fallback;
    }
}
