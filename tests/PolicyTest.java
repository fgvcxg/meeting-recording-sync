package com.junho.recordingsync;
public class PolicyTest{
 private static int n=0;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;}
 public static void main(String[] args)throws Exception{
  String a="com.android.externalstorage.documents";long now=1_800_000_000_000L;
  check(Policy.voiceFolder(a,"primary:Recordings/Voice Recorder"),"actual folder");
  check(Policy.voiceFolder(a,"primary:Voice Recorder"),"legacy exact folder");
  check(!Policy.voiceFolder(a,"primary:Recordings"),"root denied");
  check(!Policy.voiceFolder(a,"primary:Recordings/Call"),"call folder denied");
  check(!Policy.voiceFolder(a,"primary:Recordings/Voice Recorder/Call"),"subfolder denied");
  check(!Policy.voiceFolder("com.google.android.apps.docs.storage","primary:Recordings/Voice Recorder"),"alternate authority denied");
  check(Policy.audioFile("회의.m4a","audio/mp4",100,now-180000,now-240000,now),"stable audio");
  check(!Policy.audioFile("통화 녹음 123.m4a","audio/mp4",100,now-180000,now-240000,now),"call file denied");
  check(!Policy.audioFile("Call recording 123.m4a","audio/mp4",100,now-180000,now-240000,now),"English call denied");
  check(!Policy.audioFile("회.zip","application/zip",100,now-180000,now-240000,now),"non audio denied");
  check(!Policy.audioFile("회의.m4a","audio/mp4",100,now-30000,now-240000,now),"still recording denied");
  check(!Policy.audioFile("회의.m4a","audio/mp4",100,now-360000,now-240000,now),"old file default denied");
  check(!Policy.audioFile("회의.m4a","audio/mp4",0,now-180000,0,now),"empty denied");
  check(Policy.sha256("abc").equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),"sha256");
  check(Policy.googleAddress("https://www.googleapis.com/drive/v3/about"),"Google API");
  check(Policy.googleAddress("https://www.googleapis.com/upload/drive/v3/files?upload_id=x"),"resumable session");
  check(!Policy.googleAddress("https://www.googleapis.com.attacker.example/upload/drive/v3/files"),"evil domain denied");
  check(!Policy.googleAddress("https://user@www.googleapis.com/upload/drive/v3/files"),"userinfo denied");
  check(!Policy.googleAddress("http://www.googleapis.com/drive/v3/about"),"cleartext denied");
  check(!Policy.googleAddress("https://www.googleapis.com/gmail/v1/users/me"),"unrelated Google API denied");
  check(Policy.acknowledged("bytes=0-4194303",10000000)==4194304,"chunk offset");
  check(Policy.acknowledged(null,10000000)==0,"empty offset");
  try{Policy.acknowledged("bytes=0-99999999",10);throw new AssertionError("out of bounds");}catch(java.io.IOException e){n++;}
  check(!Policy.wifiOnlyAfterMigration(false,true),"old default wifi-only changes to mobile once");
  check(!Policy.wifiOnlyAfterMigration(false,false),"fresh installation supports mobile");
  check(Policy.wifiOnlyAfterMigration(true,true),"explicit wifi-only selection preserved");
  check(!Policy.wifiOnlyAfterMigration(true,false),"mobile selection preserved across restarts");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",100,now-180000,now-240000,now)==Policy.FileDecision.ELIGIBLE,"eligible classification");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",100,now-30000,now-240000,now)==Policy.FileDecision.PENDING,"pending classification");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",100,now-360000,now-240000,now)==Policy.FileDecision.BEFORE_CUTOFF,"older classification");
  check(Policy.classifyAudio("통화 녹음.m4a","audio/mp4",100,now-180000,0,now)==Policy.FileDecision.UNSUPPORTED,"excluded classification");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",100,0,0,now)==Policy.FileDecision.METADATA,"unknown timestamp blocked");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",-1,now-180000,0,now)==Policy.FileDecision.METADATA,"unknown size blocked");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",100,now+1000,0,now)==Policy.FileDecision.METADATA,"future timestamp blocked");
  check(Policy.classifyAudio("회의.m4a","audio/mp4",0,now-30000,0,now)==Policy.FileDecision.PENDING,"unfinished zero sized recording pending");
  check(Policy.directChild("primary:Recordings/Voice Recorder","primary:Recordings/Voice Recorder/a.m4a"),"single file within folder");
  check(!Policy.directChild("primary:Recordings/Voice Recorder","primary:Recordings/Call/a.m4a"),"single file outside folder denied");
  check(!Policy.directChild("primary:Recordings/Voice Recorder","primary:Recordings/Voice Recorder/nested/a.m4a"),"single nested file denied");
  check(!Policy.directChild("primary:Recordings/Voice Recorder","primary:Recordings/Voice Recorder/.."),"single parent path denied");
  System.out.println("PASS "+n+" policy checks");
 }
}
