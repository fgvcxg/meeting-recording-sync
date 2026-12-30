package com.junho.recordingsync;

import android.content.ContentResolver;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

final class DriveClient {
 static final String API="https://www.googleapis.com/drive/v3";
 static final String UPLOAD="https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,size,parents,appProperties";
 static final String FOLDER="회의 녹음";
 static final String MARKER="junho-voice-recordings-v1";
 static final int CHUNK=4*1024*1024;
 private static void requireActive(BooleanSupplier cancelled)throws InterruptedIOException{if(cancelled.getAsBoolean())throw new InterruptedIOException("동기화 일시 중지");}
 private final String token;
 DriveClient(String token){this.token=token;}

 private HttpURLConnection open(String url,String method)throws Exception{
  if(!Policy.googleAddress(url))throw new IOException("허용되지 않은 업로드 주소입니다.");
  URI u=new URI(url);
  HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();
  c.setRequestMethod(method); c.setInstanceFollowRedirects(false);
  c.setConnectTimeout(20_000);c.setReadTimeout(60_000);
  c.setRequestProperty("Authorization","Bearer "+token);
  return c;
 }
 private static String enc(String text)throws Exception{return URLEncoder.encode(text,"UTF-8");}
 private static String read(InputStream in)throws Exception{
  if(in==null)return "";try(InputStream s=in;ByteArrayOutputStream b=new ByteArrayOutputStream()){
   byte[] chunk=new byte[4096];int n;while((n=s.read(chunk))!=-1){if(b.size()+n>262144)throw new IOException("응답이 너무 큽니다.");b.write(chunk,0,n);}
   return b.toString("UTF-8");
  }
 }
 private JSONObject response(HttpURLConnection c,int... allowed)throws Exception{
  int code=c.getResponseCode();for(int a:allowed)if(a==code)return new JSONObject(read(c.getInputStream()));
  throw new IOException("Drive 요청 실패 (HTTP "+code+").");
 }
 private void json(HttpURLConnection c,JSONObject data)throws Exception{
  byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);
  c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
  c.setFixedLengthStreamingMode(bytes.length);try(OutputStream o=c.getOutputStream()){o.write(bytes);}
 }
 private JSONObject get(String suffix)throws Exception{
  HttpURLConnection c=open(API+suffix,"GET");try{return response(c,200);}finally{c.disconnect();}
 }
 void checkAccount(String email)throws Exception{
  String actual=get("/about?fields=user(emailAddress)").getJSONObject("user").getString("emailAddress");
  if(!actual.equalsIgnoreCase(email))throw new IOException("선택한 계정과 Drive 계정이 일치하지 않습니다.");
 }
 String ensurePrivateFolder()throws Exception{
  String q="trashed = false and mimeType = 'application/vnd.google-apps.folder' and 'root' in parents and appProperties has { key='recordingSyncFolder' and value='"+MARKER+"' }";
  JSONArray files=get("/files?q="+enc(q)+"&fields=files(id,name,shared),nextPageToken&pageSize=100").getJSONArray("files");
  if(files.length()>1)throw new IOException("회의녹음 폴더가 여러 개 있어 자동 연결하지 않았습니다.");
  if(files.length()==1){
   JSONObject f=files.getJSONObject(0);
   if(f.optBoolean("shared")||!FOLDER.equals(f.optString("name")))throw new IOException("기존 회의 녹음 폴더의 공유/이름을 확인하세요.");
   return f.getString("id");
  }
  JSONObject meta=new JSONObject().put("name",FOLDER).put("mimeType","application/vnd.google-apps.folder")
   .put("appProperties",new JSONObject().put("recordingSyncFolder",MARKER));
  HttpURLConnection c=open(API+"/files?fields=id,name,shared","POST");
  try{json(c,meta);JSONObject f=response(c,200,201);if(f.optBoolean("shared"))throw new IOException("공유 폴더는 지원하지 않습니다.");return f.getString("id");}finally{c.disconnect();}
 }
 void checkFolder(String id)throws Exception{
  JSONObject f=get("/files/"+enc(id)+"?fields=id,name,trashed,shared,mimeType,appProperties,parents");
  if(f.optBoolean("trashed")||f.optBoolean("shared")||!FOLDER.equals(f.optString("name"))||
    !"application/vnd.google-apps.folder".equals(f.optString("mimeType"))||
    !MARKER.equals(f.optJSONObject("appProperties")==null?"":f.optJSONObject("appProperties").optString("recordingSyncFolder")))
    throw new IOException("비공개 회의 녹음 폴더를 확인하세요. 업로드를 중지했습니다.");
 }
 private JSONObject fileById(String id)throws Exception{
  HttpURLConnection c=open(API+"/files/"+enc(id)+"?fields=id,size,parents,appProperties,trashed","GET");
  try{if(c.getResponseCode()==404)return null;return response(c,200);}finally{c.disconnect();}
 }
 private boolean complete(JSONObject f,String folder,String key,long size)throws Exception{
  if(f==null)return false;JSONArray parents=f.optJSONArray("parents");
  JSONObject p=f.optJSONObject("appProperties");
  if(f.optBoolean("trashed")||parents==null||parents.length()!=1||!folder.equals(parents.optString(0))||
    p==null||!key.equals(p.optString("recordingKey"))||f.optLong("size",-1)!=size)
    throw new IOException("기존 Drive 파일의 정보가 다릅니다. 중복 업로드를 하지 않았습니다.");
  return true;
 }
 private String generatedId()throws Exception{return get("/files/generateIds?count=1&space=drive").getJSONArray("ids").getString(0);}
 private String lookup(String folder,String key)throws Exception{
  // Keys are SHA-256 hex. Folder ID validated by Drive API; escaping protects query grammar.
  String escaped=folder.replace("\\","\\\\").replace("'","\\'");
  String q="trashed = false and '"+escaped+"' in parents and appProperties has { key='recordingKey' and value='"+key+"' }";
  JSONArray files=get("/files?q="+enc(q)+"&fields=files(id),nextPageToken&pageSize=100").getJSONArray("files");
  if(files.length()>1)throw new IOException("동일 녹음의 Drive 사본이 여러 개 있습니다.");
  return files.length()==1?files.getJSONObject(0).getString("id"):null;
 }
 private String begin(String folder,String key,String id,String name,String mime,long size)throws Exception{
  JSONObject meta=new JSONObject().put("id",id).put("name",name).put("parents",new JSONArray().put(folder))
   .put("appProperties",new JSONObject().put("recordingKey",key));
  HttpURLConnection c=open(UPLOAD,"POST");
  try{
   c.setRequestProperty("X-Upload-Content-Type",mime);c.setRequestProperty("X-Upload-Content-Length",Long.toString(size));
   json(c,meta);int code=c.getResponseCode();
   if(code==409)return null;
   if(code!=200&&code!=201)throw new IOException("Drive 업로드 시작 실패 (HTTP "+code+").");
   String location=c.getHeaderField("Location");if(location==null)throw new IOException("업로드 세션을 만들지 못했습니다.");
   // Validate before storing URL; never expose it.
   HttpURLConnection checked=open(location,"PUT");checked.disconnect();return location;
  }finally{c.disconnect();}
 }
 // Review manifests are small JSON files. Only exact generated IDs retained locally can authorize audio.
 String reserveReviewId()throws Exception{return generatedId();}
 String completedAudio(String folder,String key,long size,SharedPreferences prefs)throws Exception{
  String id=prefs.getString("id:"+folder+":"+key,"");
  if(id.isEmpty())id=lookup(folder,key);
  if(id!=null&&!id.isEmpty()&&complete(fileById(id),folder,key,size))return id;
  return null;
 }
 boolean oldDone(String folder,String key,SharedPreferences p){return p.getBoolean("done:"+folder+":"+key,false);}
 private JSONObject reviewMeta(String id)throws Exception{
  HttpURLConnection c=open(API+"/files/"+enc(id)+"?fields=id,name,size,parents,trashed,shared,mimeType,appProperties","GET");
  try{if(c.getResponseCode()==404)return null;return response(c,200);}finally{c.disconnect();}
 }
 private void validateReview(JSONObject f,String id,String folder,String opaque,String body)throws Exception{
  if(f==null||!id.equals(f.optString("id"))||!f.has("trashed")||!f.has("shared")||f.optBoolean("trashed")||f.optBoolean("shared")
    ||!"application/json".equals(f.optString("mimeType"))||f.optJSONArray("parents")==null||f.getJSONArray("parents").length()!=1
    ||!folder.equals(f.getJSONArray("parents").optString(0))
    ||f.optJSONObject("appProperties")==null||!opaque.equals(f.getJSONObject("appProperties").optString("recordingReview"))
    ||f.optLong("size",-1)!=body.getBytes(StandardCharsets.UTF_8).length)throw new IOException("검토 파일 정보 불일치");
  HttpURLConnection c=open(API+"/files/"+enc(id)+"?alt=media","GET");
  try{if(c.getResponseCode()!=200||!body.equals(read(c.getInputStream())))throw new IOException("검토 파일 내용 불일치");}finally{c.disconnect();}
 }
 void createReview(String id,String folder,String opaque,String body)throws Exception{
  JSONObject meta=new JSONObject().put("id",id).put("name",ReviewPolicy.name(opaque,"pending"))
   .put("mimeType","application/json").put("parents",new JSONArray().put(folder))
   .put("appProperties",new JSONObject().put("recordingReview",opaque));
  String boundary="review_"+UUID.randomUUID().toString().replace("-","");
  byte[] data=("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+meta+
   "\r\n--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+body+"\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
  HttpURLConnection c=open("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id","POST");
  try{c.setDoOutput(true);c.setRequestProperty("Content-Type","multipart/related; boundary="+boundary);c.setFixedLengthStreamingMode(data.length);
   try(OutputStream out=c.getOutputStream()){out.write(data);}
   int code=c.getResponseCode();if(code!=200&&code!=201&&code!=409)throw new IOException("Drive 검토 파일 생성 실패 (HTTP "+code+").");
  }finally{c.disconnect();}
 }
 String reviewName(String id,String folder,String opaque,String body)throws Exception{
  JSONObject f=reviewMeta(id);if(f==null)return null;
  validateReview(f,id,folder,opaque,body);return f.getString("name");
 }
 void markReviewUploaded(String id,String folder,String opaque,String body,String audioId)throws Exception{
  String name=reviewName(id,folder,opaque,body);
  if(ReviewPolicy.state(opaque,name,audioId)==ReviewPolicy.State.UPLOADED)return;
  if(ReviewPolicy.state(opaque,name,audioId)!=ReviewPolicy.State.APPROVED)throw new IOException("검토 승인 변경");
  HttpURLConnection c=open(API+"/files/"+enc(id)+"?fields=id,name","PATCH");
  try{json(c,new JSONObject().put("name",ReviewPolicy.name(opaque,"uploaded-"+audioId)));response(c,200);}finally{c.disconnect();}
 }
 private static void skipFully(InputStream in,long n)throws IOException{
  while(n>0){long skipped=in.skip(n);if(skipped>0)n-=skipped;else{if(in.read()<0)throw new EOFException("음성 파일의 크기가 바뀌었습니다.");n--;}}
 }
 boolean upload(ContentResolver cr,Uri uri,String folder,String key,String name,String mime,long size,
     SharedPreferences p,BooleanSupplier cancelled)throws Exception{
  requireActive(cancelled);
  String sk=folder+":"+key;String id=p.getString("id:"+sk,"");
  if(p.getBoolean("done:"+sk,false))return false;
  if(id.isEmpty()){
   id=lookup(folder,key);
   if(id!=null&&complete(fileById(id),folder,key,size)){p.edit().putBoolean("done:"+sk,true).commit();return false;}
   if(id==null){id=generatedId();if(!p.edit().putString("id:"+sk,id).commit())throw new IOException("업로드 기록 저장 실패");}
  }
  if(complete(fileById(id),folder,key,size)){p.edit().putBoolean("done:"+sk,true).remove("session:"+sk).commit();return false;}
  String session=p.getString("session:"+sk,"");
  long offset=0;
  if(!session.isEmpty()){
   HttpURLConnection c=open(session,"PUT");
   try{c.setDoOutput(true);c.setFixedLengthStreamingMode(0);c.setRequestProperty("Content-Range","bytes */"+size);try(OutputStream o=c.getOutputStream()){}
    int code=c.getResponseCode();
    if(code==200||code==201){if(!complete(fileById(id),folder,key,size))throw new IOException("완료 파일을 찾지 못했습니다.");p.edit().putBoolean("done:"+sk,true).remove("session:"+sk).commit();return true;}
    if(code==404||code==410){p.edit().remove("session:"+sk).commit();session="";}
    else if(code==308){offset=Policy.acknowledged(c.getHeaderField("Range"),size);}
    else throw new IOException("Drive 이어올리기 실패 (HTTP "+code+").");
   }finally{c.disconnect();}
  }
  if(session.isEmpty()){
   requireActive(cancelled);session=begin(folder,key,id,name,mime,size);
   if(session==null){if(complete(fileById(id),folder,key,size)){p.edit().putBoolean("done:"+sk,true).commit();return false;}throw new IOException("Drive 파일 ID 충돌을 확인하세요.");}
   if(!p.edit().putString("session:"+sk,session).commit())throw new IOException("업로드 세션 저장 실패");
  }
  requireActive(cancelled);
  try(InputStream in=cr.openInputStream(uri)){
   if(in==null)throw new IOException("녹음 파일을 읽지 못했습니다.");
   skipFully(in,offset);
   byte[] b=new byte[CHUNK];
   while(offset<size){
    if(cancelled.getAsBoolean())throw new InterruptedIOException("자동 동기화가 일시 중지되었습니다.");
    int n=(int)Math.min(CHUNK,size-offset),got=0;
    while(got<n){int r=in.read(b,got,n-got);if(r<0)throw new EOFException("녹음 파일 길이가 바뀌었습니다.");got+=r;}
    requireActive(cancelled);HttpURLConnection c=open(session,"PUT");
    try{
     c.setDoOutput(true);c.setFixedLengthStreamingMode(n);c.setRequestProperty("Content-Type",mime);
     c.setRequestProperty("Content-Range","bytes "+offset+"-"+(offset+n-1)+"/"+size);
     try(OutputStream o=c.getOutputStream()){o.write(b,0,n);}
     int code=c.getResponseCode();
     if(code==308){long ack=Policy.acknowledged(c.getHeaderField("Range"),size);if(ack!=offset+n)throw new IOException("일부 데이터 재개 필요");offset=ack;}
     else if(code==200||code==201){if(offset+n!=size||!complete(fileById(id),folder,key,size))throw new IOException("완료 파일 검증 실패");
       if(!p.edit().putBoolean("done:"+sk,true).remove("session:"+sk).commit())throw new IOException("동기화 기록 저장 실패");return true;}
     else if(code==404||code==410){p.edit().remove("session:"+sk).commit();throw new IOException("업로드 세션 만료, 다음 실행에서 다시 시도합니다.");}
     else throw new IOException("Drive 업로드 실패 (HTTP "+code+").");
    }finally{c.disconnect();}
   }
   throw new IOException("서버의 완료 응답을 받지 못했습니다. 다음 실행에서 확인합니다.");
  }
 }
}
