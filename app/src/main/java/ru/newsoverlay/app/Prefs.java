package ru.newsoverlay.app;
import android.content.*;
import java.util.*;
final class Prefs {
    static SharedPreferences get(Context c){ return c.getSharedPreferences("news_settings",Context.MODE_PRIVATE); }
    static Set<String> selected(Context c){ return new HashSet<>(get(c).getStringSet("sources",Catalog.DEFAULTS)); }
    static int num(Context c,String key,int fallback){return get(c).getInt(key,fallback);}
    static boolean bool(Context c,String key,boolean fallback){return get(c).getBoolean(key,fallback);}
    static void put(Context c,String k,int v){get(c).edit().putInt(k,v).apply();}
    static void put(Context c,String k,boolean v){get(c).edit().putBoolean(k,v).apply();}
}
