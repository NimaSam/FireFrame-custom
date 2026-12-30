package com.fireframe.home;

import android.os.Looper;
import java.util.*;
import org.json.*;

/** Regression scenarios for source disagreement, bilingual names and viewing evidence. */
public class SportsMatchTest {
    static int checks;
    static final long NOW = 1_798_500_000_000L, START=NOW+3_600_000L;
    static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
    static SportsFeed.Event fixture(String id,String category,String title,String status,String source,String broadcaster) {
        return new SportsFeed.Event(id,category,title,START,START+9_000_000L,true,false,status,source,"",broadcaster,"2–1");
    }
    static JSONObject listing(String channel,String title,long start)throws Exception {
        return new JSONObject().put("id",channel).put("channel",channel).put("title",title).put("sport",1)
            .put("competition","لیگ برتر انگلیس").put("start",start).put("end",start+10_800_000L);
    }
    static List<SportsFeed.Event> merge(List<SportsFeed.Event> fixtures,JSONArray rows,long checked) {
        return SportsFeed.mergeIranGuide(fixtures,rows,checked,NOW);
    }
    public static void main(String[] args)throws Exception {
        if (Looper.getMainLooper()==null) Looper.prepareMainLooper();
        check(SportsMatch.sameTeams("Tottenham Hotspur vs Brighton & Hove Albion","تاتنهام vs برایتون"),"Bilingual Premier League");
        check(SportsMatch.sameTeams("Manchester City vs Everton","اورتون vs منچسترسیتی"),"Reversed listing order");
        check(SportsMatch.sameTeams("Kheybar Khorramabad vs Esteghlal","خيبر خرم‌آباد vs استقلال"),"Arabic letters and ZWNJ");
        check(!SportsMatch.sameTeams("استقلال vs سپاهان","تراکتور vs پرسپولیس"),"Persian names must not collapse to empty key");
        check(!SportsMatch.sameTeams("Esteghlal vs Sepahan","Esteghlal Khuzestan vs Sepahan"),"Different Iranian clubs");
        check(!SportsMatch.sameTeams("Manchester City Women vs Everton Women","Manchester City vs Everton"),"Women's teams remain distinct");
        check(!SportsMatch.sameTeams("Iran U21 vs Germany U21","Iran vs Germany"),"Youth teams remain distinct");
        check(!SportsMatch.sameTeams("Tournament dates","Tournament dates"),"No teams means no fixture identity");
        check(!SportsMatch.sameTeams(" vs Brighton"," vs Brighton"),"Empty side rejected");
        JSONArray rows=new JSONArray().put(listing("Varzesh TV","تاتنهام vs برایتون",START+120_000L));
        SportsFeed.Event original=fixture("espn-1","premier","Tottenham Hotspur vs Brighton & Hove Albion","scheduled","ESPN","Prime Video");
        List<SportsFeed.Event> out=merge(Arrays.asList(original),rows,NOW);
        check(out.size()==1,"Merged instead of duplicate");
        check(out.get(0).id.equals("espn-1") && out.get(0).title.equals(original.title),"Preserve fixture identity and English title");
        check(out.get(0).iptvChannels.equals(Arrays.asList("Varzesh TV")),"Stable viewing channel attached");
        check(out.get(0).broadcaster.contains("Prime Video"),"Other provider preserved");
        check(out.get(0).listingMatched,"Independent fixture corroboration recorded");
        check(!out.get(0).live(START+10_000L),"Schedule is never inferred live");
        boolean immutable=false;try{out.get(0).iptvChannels.add("bad");}catch(UnsupportedOperationException e){immutable=true;}
        check(immutable,"Immutable channel evidence");
        rows.put(listing("IRIB 3","تاتنهام vs برایتون",START));
        out=merge(Arrays.asList(original),rows,NOW);
        check(out.size()==1 && out.get(0).iptvChannels.size()==2,"Two channel alternatives, one event");
        out=merge(Collections.emptyList(),rows,NOW);
        check(out.size()==1 && !out.get(0).listingMatched && out.get(0).iptvChannels.size()==2,"Standalone listings remain scheduled and deduplicated");
        check(merge(Arrays.asList(original),rows,NOW-IranGuide.MAX_AGE-1).get(0).iptvChannels.isEmpty(),"Expired evidence excluded");
        check(merge(Arrays.asList(original),rows,NOW+1).get(0).iptvChannels.isEmpty(),"Future cache clock rejected");
        out=merge(Arrays.asList(original),rows,NOW-25*3_600_000L);
        check(out.get(0).listingValid(NOW) && out.get(0).listingCheckedAt==NOW-25*3_600_000L,"Overdue schedule retains age for warning");
        JSONArray wrongTime=new JSONArray().put(listing("Varzesh TV","تاتنهام vs برایتون",START+10*60_000L));
        out=merge(Arrays.asList(original),wrongTime,NOW);
        check(out.size()==1 && out.get(0).iptvChannels.isEmpty(),"Conflicting kickoff suppresses viewing claim");
        for(String status:Arrays.asList("postponed","cancelled","finished")) {
            out=merge(Arrays.asList(fixture("espn-2","premier",original.title,status,"ESPN","")),rows,NOW);
            check(out.size()==1 && out.get(0).iptvChannels.isEmpty() && !out.get(0).watchable(),"Do not revive "+status+" fixture");
        }
        out=merge(Arrays.asList(original,fixture("tv-1","premier","Spurs vs Brighton","scheduled","FotMob TV guide","ZDF")),rows,NOW);
        check(out.size()==1 && out.get(0).broadcaster.contains("ZDF") && out.get(0).broadcaster.contains("Prime Video"),"Duplicate feed records retain all providers");
        out=merge(Arrays.asList(fixture("a","iran_football","استقلال vs سپاهان","scheduled","A",""),fixture("b","iran_football","تراکتور vs پرسپولیس","scheduled","B","")),new JSONArray(),NOW);
        check(out.size()==2,"Simultaneous domestic fixtures are separate");
        out=merge(Arrays.asList(fixture("a","champions",original.title,"scheduled","ESPN","")),rows,NOW);
        check(out.size()==2 && out.get(0).iptvChannels.isEmpty(),"Competition must match");
        JSONArray unknownChannel=new JSONArray().put(listing("Unknown TV","تاتنهام vs برایتون",START));
        check(merge(Arrays.asList(original),unknownChannel,NOW).get(0).iptvChannels.isEmpty(),"Unknown destination rejected");
        check(ImdConnect.channel("Unknown TV")==null,"Intent allowlist");
        check(ImdConnect.channel("IRIB 3").getStringExtra("channel_id").equals("IRIB3.ir"),"Intent uses exact channel ID");
        check(ImdConnect.sports().getBooleanExtra("sports",false),"SportsHub intent");
        System.out.println("PASS: "+checks+" sports matching and navigation contract checks");
    }
}
