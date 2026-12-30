package fr.example.habilitation.serveur;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Client HTTP minimal des tests. */
final class Http {

    private Http() {
    }

    static Reponse http(String methode, String url, String corps, String type, String autorisation)
            throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod(methode);
        if (autorisation != null) {
            h.setRequestProperty("Authorization", autorisation);
        }
        if (corps != null) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", type);
            try (OutputStream out = h.getOutputStream()) {
                out.write(corps.getBytes(StandardCharsets.UTF_8));
            }
        }
        int statut = h.getResponseCode();
        ByteArrayOutputStream recu = new ByteArrayOutputStream();
        try (InputStream in = statut >= 400 ? h.getErrorStream() : h.getInputStream()) {
            byte[] t = new byte[4096];
            for (int n; in != null && (n = in.read(t)) != -1;) {
                recu.write(t, 0, n);
            }
        }
        return new Reponse(statut, recu.toString("UTF-8"));
    }

    static String formulaire(Map<String, String> champs) throws Exception {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : champs.entrySet()) {
            s.append(s.length() == 0 ? "" : "&").append(e.getKey()).append('=')
                    .append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        return s.toString();
    }

    static final class Reponse {

        final int statut;
        final String corps;

        private Reponse(int statut, String corps) {
            this.statut = statut;
            this.corps = corps;
        }
    }
}
