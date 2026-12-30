package com.fireframe.home;

import android.content.Context;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Serves the two curated channel catalogs to IMD TV on the same device. */
final class LocalPlaylists {
    private static boolean started;
    static synchronized void start(Context context) {
        if (started) return;
        Context app = context.getApplicationContext();
        IranGuide.start(app);
        started = true;
        new Thread(() -> {
            try (ServerSocket server = new ServerSocket()) {
                server.setReuseAddress(true);
                server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 8766), 8);
                while (!server.isClosed()) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(3000);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
                        String request = reader.readLine();
                        String[] parts = request == null ? new String[0] : request.split(" ", 3);
                        String path = parts.length < 2 ? "" : parts[1];
                        String asset = path.equals("/persian-iran.m3u") ? "persian-iran.m3u"
                                : path.equals("/sports-worldwide.m3u") ? "sports-worldwide.m3u" : null;
                        OutputStream output = client.getOutputStream();
                        if (path.equals("/iran-guide.xml")) {
                            byte[] bytes = IranGuide.xml(app).getBytes(StandardCharsets.UTF_8);
                            output.write(("HTTP/1.1 200 OK\r\nContent-Type: application/xml; charset=utf-8\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                            output.write(bytes);
                        } else if (asset == null) {
                            output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                        } else {
                            ByteArrayOutputStream data = new ByteArrayOutputStream();
                            try (InputStream input = app.getAssets().open("iptv/" + asset)) {
                                byte[] buffer = new byte[8192];
                                for (int n; (n = input.read(buffer)) != -1;) data.write(buffer, 0, n);
                            }
                            byte[] bytes = data.toByteArray();
                            String headers = "HTTP/1.1 200 OK\r\nContent-Type: application/x-mpegURL; charset=utf-8\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n";
                            output.write(headers.getBytes(StandardCharsets.US_ASCII));
                            output.write(bytes);
                        }
                        output.flush();
                    } catch (Exception failure) {
                        Log.i("FireFramePlaylists", "Client disconnected: " + failure.getClass().getSimpleName());
                    }
                }
            } catch (IOException failure) {
                Log.w("FireFramePlaylists", "Cannot start playlist server", failure);
            } finally {
                synchronized (LocalPlaylists.class) { started = false; }
            }
        }, "Local IPTV catalogs").start();
    }
}
