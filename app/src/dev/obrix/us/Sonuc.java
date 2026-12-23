package dev.obrix.us;

import java.util.LinkedHashMap;
import java.util.Map;

/** Köprü cevaplarının ortak biçimi: {ok:true, mesaj:"..."} veya {ok:false, hata:"..."}. */
public final class Sonuc {
    private Sonuc() {
    }

    public static Map<String, Object> basarili(String mesaj) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("mesaj", mesaj == null ? "" : mesaj);
        return m;
    }

    public static Map<String, Object> hata(String mesaj) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", false);
        m.put("hata", mesaj == null ? "Bir hata oluştu" : mesaj);
        return m;
    }
}
