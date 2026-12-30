package com.fireframe.home;
import java.nio.file.*;
import java.util.*;
import org.json.*;
public class IranGuideParserTest {
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception {
  String page=new String(Files.readAllBytes(Paths.get(args.length>0?args[0]:"tests/fixtures/iran-guide.html")),"UTF-8");
  java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("UTC"));
  long now=f.parse("2026-12-29T08:00:00").getTime();
  JSONArray rows=IranGuide.parse(page,now);
  check(rows.length()==4,"Four explicitly listed TV broadcasts expected");
  check(rows.getJSONObject(0).getString("channel").equals("IRIB 3"),"Channel 1 mapping");
  check(rows.getJSONObject(1).getString("channel").equals("Varzesh TV"),"Channel 2 mapping");
  check(rows.getJSONObject(0).getLong("start")==f.parse("2026-12-29T12:00:00").getTime(),"UTC time, not Tehran or Berlin");
  check(IranGuide.parse(page,now+8*IranGuide.DAY).length()==0,"Expired entries removed");
  check(IranGuide.parse(page.replace("\\\"tvChannel\\\":1","\\\"tvChannel\\\":99"),now).length()==2,"Unknown channel rejected");
  String wrong=page.replace("\\\"startTime\\\":\\\"15:30\\\"","\\\"startTime\\\":\\\"15:31\\\"");
  check(IranGuide.parse(wrong,now).length()==3,"Timezone mismatch rejected");
  boolean rejected=false;try{IranGuide.parse("<html>Unavailable</html>",now);}catch(Exception e){rejected=true;}
  check(rejected,"Error page must not overwrite cache as empty schedule");
  check(IranGuide.escape("A&B<\"").equals("A&amp;B&lt;&quot;"),"XML escaping");
  check(IranGuide.category(rows.getJSONObject(0)).equals("iran_football"),"Iran football category");
  System.out.println("PASS: 10 parser, channel, timezone, expiry, error and XML checks");
 }
}
