package com.fireframe.home;
import java.util.*;
public class CustomUpgradeTest {
    static int checks;
    static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
    public static void main(String[] args) {
        Map<String,Object> before=new HashMap<>();
        before.put("dock","b,a,com.amazon.cast.sink");before.put("brandColors",false);
        Set<String> hidden=new HashSet<>(Arrays.asList("z","a"));before.put("hiddenApps",hidden);
        before.put("sports_prime",true);before.put("weather_city","Custom City");
        Map<String,Object> changes=CustomUpgrade.additions(before);
        check(changes.get("icons").equals("white"),"Legacy monochrome selection preserved");
        check(changes.get("hidden_apps").equals("a,z"),"Legacy hidden apps migrated deterministically");
        check(changes.get("dock_size").equals("compact"),"Previous compact card size preserved");
        check(changes.get("date").equals("on"),"Existing date remains visible");
        check(!changes.containsKey("dock"),"Custom app ordering untouched");
        check(!changes.containsKey("sports_prime"),"Sports services untouched");
        check(!changes.containsKey("weather_city"),"Custom location untouched");
        check(before.size()==5 && hidden.size()==2,"Migration does not mutate supplied map or set");
        Map<String,Object> migrated=new HashMap<>(before);migrated.putAll(changes);
        check(CustomUpgrade.additions(migrated).isEmpty(),"Migration runs once");
        Map<String,Object> modern=new HashMap<>(before);modern.put("icons","auto");modern.put("hidden_apps","new");modern.put("date","off");modern.put("dock_size","normal");
        Map<String,Object> preserve=CustomUpgrade.additions(modern);
        for(String key:Arrays.asList("icons","hidden_apps","date","dock_size"))check(!preserve.containsKey(key),"Existing upstream preference retained: "+key);
        check(CustomUpgrade.additions(Collections.emptyMap()).get("icons").equals("color"),"Previous default color mode preserved");
        System.out.println("PASS "+checks+" custom-upgrade checks");
    }
}
