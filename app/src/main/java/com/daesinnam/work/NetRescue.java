package com.daesinnam.work;

import android.util.Base64;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 1.0.22: AI 요청의 "다른 길"(Electron net.fetch 대신).
 *
 * 이음오피스는 AI 서버(OpenAI 로그인 등) 앞의 보안 관문(Cloudflare)이 Node의 접속을 봇으로 보고
 * 403 차단 페이지를 주면, 크롬 계열 통신(Electron net.fetch)으로 한 번 더 보냅니다.
 * 덜누름 워크의 가짜 Electron에서는 그 "다른 길"도 같은 Node라서 똑같이 막혔고,
 * ChatGPT 로그인 마지막 단계(토큰 교환)가 403 → "OpenAI가 이 연결을 받아 주지 않았다"로 끝났습니다.
 * → 안드로이드의 통신(OkHttp · 안드로이드 TLS)으로 보냅니다. ChatGPT 안드로이드 앱과 같은 계열의 접속입니다.
 *
 * 아무 주소나 보내지 않도록 https의 AI 서비스 주소만 받습니다.
 */
final class NetRescue {
    private NetRescue() { }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final String[] HOSTS = {
            "auth.openai.com", "chatgpt.com", "api.openai.com", "openai.com",
            "api.anthropic.com", "console.anthropic.com", "claude.ai",
            "generativelanguage.googleapis.com", "oauth2.googleapis.com", "www.googleapis.com",
            "openrouter.ai", "api.groq.com", "api.mistral.ai", "api.deepseek.com",
    };

    static boolean allowed(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
            String h = u.getHost().toLowerCase(java.util.Locale.ROOT);
            for (String ok : HOSTS) if (h.equals(ok) || h.endsWith("." + ok)) return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /** {ok, status, headers:{}, body(base64)} 또는 {ok:false, error} */
    static JSONObject fetch(String url, String method, JSONObject headers, String bodyB64) {
        JSONObject out = new JSONObject();
        try {
            if (!allowed(url)) return out.put("ok", false).put("error", "허용하지 않은 주소");
            String m = method == null || method.isEmpty() ? "GET" : method.toUpperCase(java.util.Locale.ROOT);
            Request.Builder b = new Request.Builder().url(url);
            String type = null;
            if (headers != null) {
                for (Iterator<String> it = headers.keys(); it.hasNext(); ) {
                    String k = it.next();
                    String v = headers.optString(k);
                    String lk = k.toLowerCase(java.util.Locale.ROOT);
                    if (lk.equals("content-length") || lk.equals("host") || lk.equals("connection") || lk.equals("accept-encoding")) continue;
                    if (lk.equals("content-type")) type = v;
                    b.header(k, v);
                }
            }
            RequestBody body = null;
            if (bodyB64 != null && !bodyB64.isEmpty()) {
                byte[] bytes = Base64.decode(bodyB64, Base64.DEFAULT);
                body = RequestBody.create(bytes, type != null ? MediaType.parse(type) : null);
            } else if (m.equals("POST") || m.equals("PUT") || m.equals("PATCH")) {
                body = RequestBody.create(new byte[0], null);
            }
            b.method(m, body);
            try (Response r = HTTP.newCall(b.build()).execute()) {
                JSONObject h = new JSONObject();
                for (String name : r.headers().names()) h.put(name.toLowerCase(java.util.Locale.ROOT), r.header(name));
                ResponseBody rb = r.body();
                byte[] data = rb != null ? rb.bytes() : new byte[0];
                out.put("ok", true).put("status", r.code()).put("headers", h)
                        .put("body", Base64.encodeToString(data, Base64.NO_WRAP));
            }
        } catch (Exception e) {
            try { out.put("ok", false).put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
        }
        return out;
    }
}
