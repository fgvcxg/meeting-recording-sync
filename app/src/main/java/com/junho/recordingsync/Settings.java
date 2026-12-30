package com.junho.recordingsync;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
final class Settings {
 static SharedPreferences p(Context c){return c.getSharedPreferences("settings",Context.MODE_PRIVATE);}
 private static final String MOBILE_DEFAULT_MIGRATED="mobile_default_v101";
 static synchronized boolean wifiOnly(Context c){
  SharedPreferences prefs=p(c);
  boolean done=prefs.getBoolean(MOBILE_DEFAULT_MIGRATED,false);
  boolean old=prefs.getBoolean("wifi",false);
  if(done)return old;
  boolean next=Policy.wifiOnlyAfterMigration(done,old);
  // Atomic, one-time update. Leaves folder, OAuth state, scheduling flag and upload history unchanged.
  return prefs.edit().putBoolean("wifi",next).putBoolean(MOBILE_DEFAULT_MIGRATED,true).commit()?next:old;
 }
 static synchronized void setWifiOnly(Context c,boolean value){
  // User choices made after first migration are never overwritten by later app starts.
  p(c).edit().putBoolean("wifi",value).putBoolean(MOBILE_DEFAULT_MIGRATED,true).apply();
 }
 static synchronized boolean migrateReview(Context c){
  SharedPreferences p=p(c);
  if(p.getBoolean("review_v103",false))return true;
  // On upgrade stop old automatic jobs and exclude all pre-upgrade recordings.
  boolean ok=p.edit().putLong("cutoff",System.currentTimeMillis()).putBoolean("auto",false)
    .putBoolean("review_v103",true).putString("status","승인 우선 방식으로 변경 완료 · 자동 동기화를 다시 시작하세요.").putLong("last",System.currentTimeMillis()).commit();
  if(ok)SyncJob.pause(c);
  return ok;
 }
 static boolean folderValid(String uri){try{Uri u=Uri.parse(uri);return Policy.voiceFolder(u.getAuthority(),DocumentsContract.getTreeDocumentId(u));}catch(Exception e){return false;}}
 static void status(Context c,String s){p(c).edit().putString("status",s).putLong("last",System.currentTimeMillis()).apply();}
 static boolean ready(Context c){SharedPreferences p=p(c);return folderValid(p.getString("tree","")) && p.getString("email","").contains("@") && !p.getString("driveFolder","").isEmpty() && p.getBoolean("authReady",false);}
}
