package com.fireframe.home;
import java.util.*;
import java.io.*;
import org.json.*;
public class MaintenanceBackupTest {
 static int checks;
 static void check(boolean b,String name){checks++;if(!b)throw new AssertionError(name);}
 interface Bad {void run()throws Exception;}
 static void rejects(Bad b,String name)throws Exception{boolean rejected=false;try{b.run();}catch(Exception e){rejected=true;}check(rejected,name);}
 static JSONObject backup()throws Exception{return new JSONObject().put("format","FireFrame maintenance").put("schema",1).put("createdAt",1234).put("preferences",new JSONObject());}
 public static void main(String[] args)throws Exception {
  Map<String,Object> before=new HashMap<>();before.put("text","تهران");before.put("enabled",true);before.put("count",42);before.put("time",Long.MAX_VALUE);before.put("volume",0.25f);before.put("apps",new HashSet<>(Arrays.asList("a","b")));before.put("sportsReturnUntil",123L);before.put("update_old","skip");before.put("reminder_test",true);before.put("crashes","1,2,3");before.put("safe_until",123L);
  Map<String,Object> after=MaintenanceBackup.decodePreferences(new JSONObject(MaintenanceBackup.preferences(before).toString()));
  check(after.size()==6,"Transient navigation/update/reminder state omitted");
  for(String key:Arrays.asList("text","enabled","count","time","volume","apps"))check(before.get(key).equals(after.get(key)),"Typed roundtrip: "+key);
  MaintenanceBackup.validate(backup());check(true,"Valid envelope");
  rejects(()->MaintenanceBackup.validate(backup().put("schema",2)),"Future schema rejected");
  rejects(()->MaintenanceBackup.validate(backup().put("createdAt",0)),"Missing date rejected");
  rejects(()->MaintenanceBackup.validate(backup().put("wallpaper","bm90IGEgcGhvdG8=")),"Corrupt wallpaper rejected");
  rejects(()->MaintenanceBackup.validate(backup().put("connect","bad")),"Malformed Connect payload rejected");
  rejects(()->MaintenanceBackup.decodePreferences(new JSONObject("{\"x\":{\"type\":\"boolean\",\"value\":\"true\"}}")),"String cannot become boolean");
  rejects(()->MaintenanceBackup.decodePreferences(new JSONObject("{\"x\":{\"type\":\"integer\",\"value\":2147483648}}")),"Integer overflow rejected");
  rejects(()->MaintenanceBackup.decodePreferences(new JSONObject("{\"x\":{\"type\":\"long\",\"value\":1.5}}")),"Fractional timestamp rejected");
  rejects(()->MaintenanceBackup.decodePreferences(new JSONObject("{\"sportsReturnUntil\":{\"type\":\"long\",\"value\":1}}")),"Transient state cannot be restored");
  rejects(()->MaintenanceBackup.decodePreferences(new JSONObject("{\"x\":{\"type\":\"strings\",\"value\":[1]}}")),"Non-string app selection rejected");
  rejects(()->MaintenanceBackup.read(new ByteArrayInputStream(new byte[20]),19),"Oversized input rejected");
  System.out.println("PASS "+checks+" maintenance checks");
 }
}
