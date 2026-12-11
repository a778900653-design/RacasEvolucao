package com.racas.evolucao;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Clima real via Open-Meteo (API gratuita, sem chave). Falhou? o jogo segue com céu limpo. */
public final class Weather {
    // Coordenadas fixas (São Paulo). Troque para o seu local se quiser.
    private static final String URL_API = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=-23.55&longitude=-46.63&current=weather_code,cloud_cover,temperature_2m,wind_speed_10m";

    public static volatile float cloud = 0.25f, rain = 0f, fog = 0f, wind = 8f;
    public static volatile String label = "Clima: limpo";
    private static long last;

    private Weather() {}

    public static void refresh() {
        long now = System.currentTimeMillis();
        if (now - last < 600_000L) return;
        last = now;
        Thread t = new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(URL_API).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject cur = new JSONObject(sb.toString()).getJSONObject("current");
                apply(cur.getInt("weather_code"), (float) cur.getDouble("cloud_cover") / 100f,
                        (float) cur.optDouble("temperature_2m", Double.NaN), (float) cur.optDouble("wind_speed_10m", 8.0));
            } catch (Exception e) {
                last = System.currentTimeMillis() - 540_000L; // tenta de novo em 1 min
            }
        }, "weather");
        t.setDaemon(true);
        t.start();
    }

    static void apply(int code, float cc, float temp, float windKmh) {
        cloud = Math.max(0f, Math.min(1f, cc));
        wind = Math.max(0f, Math.min(80f, windKmh));
        boolean rainy = (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
        rain = rainy ? ((code >= 61 || code >= 80) ? 1f : 0.5f) : 0f;
        fog = (code == 45 || code == 48) ? 1f : 0f;
        String sky = rainy ? "chuva" : fog > 0 ? "neblina" : cloud > 0.6f ? "nublado" : cloud > 0.25f ? "parcial" : "limpo";
        label = "Clima real: " + sky + (Float.isNaN(temp) ? "" : " " + Math.round(temp) + "°C")
                + " vento " + Math.round(wind) + " km/h";
    }
}
