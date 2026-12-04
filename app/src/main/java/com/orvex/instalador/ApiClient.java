package com.orvex.instalador;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class ApiClient {
    private ApiClient() { }

    public static JSONObject post(String endpoint, JSONObject body) throws Exception {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(endpoint);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new SecurityException("Solo se permiten conexiones HTTPS.");
            }
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = readAll(stream);
            if (status < 200 || status >= 300) {
                String detail = "El servidor respondió HTTP " + status;
                try {
                    JSONObject error = new JSONObject(response);
                    if (error.has("error")) detail = error.optString("error", detail);
                    else if (error.has("message")) detail = error.optString("message", detail);
                } catch (Exception ignored) { }
                throw new Exception(detail);
            }
            return new JSONObject(response);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }


    public static void downloadApk(String endpoint, String token, File destination,
                                   String expectedSha256) throws Exception {
        HttpURLConnection connection = null;
        File temporary = new File(destination.getParentFile(), destination.getName() + ".part");
        try {
            URL url = new URL(endpoint);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new SecurityException("Solo se permiten conexiones HTTPS.");
            }
            if (expectedSha256 == null || !expectedSha256.matches("[0-9a-f]{64}")) {
                throw new SecurityException("Huella SHA-256 del APK inválida.");
            }
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(120000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/vnd.android.package-archive");
            connection.setRequestProperty("Authorization", "Bearer " + token);

            int status = connection.getResponseCode();
            if (status != 200) {
                String detail = "El servidor respondió HTTP " + status;
                InputStream error = connection.getErrorStream();
                if (error != null) {
                    String body = readAll(error);
                    try {
                        JSONObject json = new JSONObject(body);
                        detail = json.optString("error", detail);
                    } catch (Exception ignored) { }
                }
                throw new Exception(detail);
            }
            String headerSha256 = connection.getHeaderField("X-ORVEX-SHA256");
            if (headerSha256 == null || !MessageDigest.isEqual(
                    expectedSha256.getBytes(StandardCharsets.US_ASCII),
                    headerSha256.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
                throw new SecurityException("La huella del archivo no coincide con la autorización.");
            }

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[16384];
                int count;
                long total = 0;
                while ((count = in.read(buffer)) != -1) {
                    total += count;
                    if (total > 100L * 1024L * 1024L) {
                        throw new Exception("El APK supera el tamaño permitido.");
                    }
                    digest.update(buffer, 0, count);
                    out.write(buffer, 0, count);
                }
                out.getFD().sync();
                if (total <= 0) throw new Exception("El servidor entregó un archivo vacío.");
            }
            String actual = toHex(digest.digest());
            if (!MessageDigest.isEqual(expectedSha256.getBytes(StandardCharsets.US_ASCII),
                    actual.getBytes(StandardCharsets.US_ASCII))) {
                throw new SecurityException("La verificación SHA-256 del APK falló.");
            }
            if (destination.exists() && !destination.delete()) {
                throw new Exception("No se pudo reemplazar el archivo temporal anterior.");
            }
            if (!temporary.renameTo(destination)) {
                throw new Exception("No se pudo guardar el APK descargado.");
            }
        } catch (Exception e) {
            temporary.delete();
            throw e;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "{}";
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                if (out.size() > 65536) throw new Exception("Respuesta del servidor demasiado grande.");
            }
            return out.toString("UTF-8");
        }
    }
}
