package com.fireframe.home;

import android.content.SharedPreferences;
import java.util.*;

/** Translate only missing upstream settings; never replace the user's app order or custom data. */
final class CustomUpgrade {
    static Map<String,Object> additions(Map<String,?> saved) {
        Map<String,Object> out=new HashMap<>();
        if (Boolean.TRUE.equals(saved.get("custom_upstream_150"))) return out;
        if (!saved.containsKey("icons")) out.put("icons",Boolean.FALSE.equals(saved.get("brandColors"))?"white":"color");
        if (!saved.containsKey("weather")) out.put("weather","on");
        if (!saved.containsKey("date")) out.put("date","on");
        if (!saved.containsKey("dock_size")) out.put("dock_size","compact");
        if (!saved.containsKey("hidden_apps")) {
            Object old=saved.get("hiddenApps");
            if (old instanceof Set) {
                List<String> names=new ArrayList<>();for(Object value:(Set<?>)old)if(value instanceof String)names.add((String)value);
                Collections.sort(names);out.put("hidden_apps",android.text.TextUtils.join(",",names));
            }
        }
        out.put("custom_upstream_150",true);
        return out;
    }
    static void migrate(SharedPreferences prefs) {
        Map<String,Object> changes=additions(prefs.getAll());if(changes.isEmpty())return;
        SharedPreferences.Editor edit=prefs.edit();
        for(Map.Entry<String,Object> entry:changes.entrySet()) {
            if(entry.getValue() instanceof String)edit.putString(entry.getKey(),(String)entry.getValue());
            else edit.putBoolean(entry.getKey(),(Boolean)entry.getValue());
        }
        edit.apply();
    }
}
