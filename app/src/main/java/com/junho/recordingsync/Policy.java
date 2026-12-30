package com.junho.recordingsync;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

final class Policy {
 // v1.0.1 deliberately changes the initial network choice once. Later choices are preserved.
 static boolean wifiOnlyAfterMigration(boolean migrated,boolean storedWifiOnly){return migrated&&storedWifiOnly;}
 static final long STABLE_MS = 120_000L;
 static boolean voiceFolder(String authority, String id) {
  if (!"com.android.externalstorage.documents".equals(authority) || id == null) return false;
  String normalized=id.toLowerCase(Locale.ROOT);
  return normalized.equals("primary:recordings/voice recorder") || normalized.equals("primary:voice recorder");
 }
 static boolean directChild(String root,String id){
  if(root==null||id==null||!id.startsWith(root+"/"))return false;
  String relative=id.substring(root.length()+1);
  return !relative.isEmpty()&&!relative.contains("/")&&!relative.equals(".")&&!relative.equals("..");
 }
 enum FileDecision { ELIGIBLE, PENDING, BEFORE_CUTOFF, UNSUPPORTED, METADATA }
 static FileDecision classifyAudio(String name,String mime,long size,long modified,long cutoff,long now){
  if(name==null||name.startsWith(".")||name.indexOf('/')>=0)return FileDecision.UNSUPPORTED;
  String f=name.toLowerCase(Locale.ROOT);
  if(f.contains("call recording")||f.contains("통화 녹음")||f.startsWith("call_"))return FileDecision.UNSUPPORTED;
  if(!f.matches(".*\\.(m4a|mp3|wav|aac|amr|3ga|ogg|flac)$"))return FileDecision.UNSUPPORTED;
  if(mime!=null&&!mime.startsWith("audio/")&&!mime.equals("application/octet-stream")&&!mime.equals("application/ogg"))return FileDecision.UNSUPPORTED;
  if(size<0||modified<=0||modified>now)return FileDecision.METADATA;
  if(modified<cutoff)return FileDecision.BEFORE_CUTOFF;
  if(size==0||modified>now-STABLE_MS)return FileDecision.PENDING;
  return FileDecision.ELIGIBLE;
 }
 static boolean audioFile(String name,String mime,long size,long modified,long cutoff,long now){
  return classifyAudio(name,mime,size,modified,cutoff,now)==FileDecision.ELIGIBLE;
 }
 static boolean googleAddress(String address) {
  try {
   java.net.URI u=new java.net.URI(address);
   return "https".equals(u.getScheme()) && u.getUserInfo()==null && u.getPort()==-1 &&
    ("www.googleapis.com".equals(u.getHost())||"content.googleapis.com".equals(u.getHost())) &&
    (u.getPath().startsWith("/drive/v3/")||u.getPath().startsWith("/upload/drive/v3/"));
  } catch(Exception e) {return false;}
 }
 static long acknowledged(String range,long total) throws java.io.IOException {
  if(range==null||range.isEmpty())return 0;
  if(!range.matches("bytes=0-[0-9]+"))throw new java.io.IOException("업로드 위치 응답을 확인할 수 없습니다.");
  try {
   long n=Math.addExact(Long.parseLong(range.substring(8)),1);
   if(n<0||n>total)throw new java.io.IOException("잘못된 업로드 위치입니다.");
   return n;
  }catch(ArithmeticException|NumberFormatException e){throw new java.io.IOException("잘못된 업로드 위치입니다.");}
 }
 static String sha256(String v) throws Exception {
  byte[] b=MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8));
  StringBuilder out=new StringBuilder(); for(byte x:b)out.append(String.format(Locale.ROOT,"%02x",x&255)); return out.toString();
 }
}
