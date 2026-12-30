package com.junho.recordingsync;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.google.android.gms.common.api.ApiException;
import static android.provider.DocumentsContract.Document.*;

final class SyncEngine {
 private static final ReentrantLock LOCK=new ReentrantLock(true);
 static class Item {
  String id,name,mime;long size,modified;
  Item(String i,String n,String m,long s,long t){id=i;name=n;mime=m;size=s;modified=t;}
 }
 static class Scan {
  final List<Item> eligible=new ArrayList<>();
  int found,pending,older,excluded,metadata,uploaded,duplicate,failed,waiting,skipped;
  String error="";
  int remaining(){return Math.max(0,eligible.size()-uploaded-duplicate-failed-waiting-skipped);}
  String counts(){return "폴더 파일 "+found+"개 · 업로드 대상 "+eligible.size()+"개\n"+
   "안정화 대기 "+pending+"개 · 연결 이전 "+older+"개 · 제외 "+excluded+"개 · 정보 확인 불가 "+metadata+"개";}
  String result(){return "승인 후 업로드 "+uploaded+"개 · 승인 대기 "+waiting+"개 · 제외 요청 "+skipped+"개 · 이미 완료 "+duplicate+"개 · 처리 실패 "+failed+"개 · 대상 미처리 "+remaining()+"개\n"+counts()+(error.isEmpty()?"":"\n"+error);}
 }
 static Scan files(Context c,Uri tree,long cutoff,String selected)throws Exception{
  if(!Settings.folderValid(tree.toString()))throw new IOException("일반 음성 녹음 폴더만 연결할 수 있습니다.");
  ContentResolver cr=c.getContentResolver();String root=DocumentsContract.getTreeDocumentId(tree);
  if(selected!=null&&!Policy.directChild(root,selected))throw new IOException("선택한 파일은 연결된 일반 녹음 폴더의 직접 파일이 아닙니다.");
  Uri children=selected==null?DocumentsContract.buildChildDocumentsUriUsingTree(tree,root):DocumentsContract.buildDocumentUriUsingTree(tree,selected);
  Scan result=new Scan();long now=System.currentTimeMillis();
  String[] fields={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
  try(Cursor x=cr.query(children,fields,null,null,null)){
   if(x==null)throw new IOException("녹음 폴더 확인 실패");
   while(x.moveToNext()){
    String id=x.getString(0),name=x.getString(1),mime=x.getString(2);long size=x.isNull(3)?-1:x.getLong(3),date=x.isNull(4)?-1:x.getLong(4);
    if(MIME_TYPE_DIR.equals(mime))continue;
    result.found++;
    if(!Policy.directChild(root,id)||(selected!=null&&!selected.equals(id))){result.excluded++;continue;}
    String key=Policy.sha256(id+"\n"+size+"\n"+date);
    SharedPreferences prefs=Settings.p(c);
    boolean existing=prefs.contains("review:"+prefs.getString("driveFolder","")+":"+key);
    switch(Policy.classifyAudio(name,mime,size,date,existing?0:cutoff,now)){
     case ELIGIBLE:result.eligible.add(new Item(id,name,mime,size,date));break;
     case PENDING:result.pending++;break;
     case BEFORE_CUTOFF:result.older++;break;
     case UNSUPPORTED:result.excluded++;break;
     case METADATA:result.metadata++;break;
    }
   }
  }
  result.eligible.sort(Comparator.comparingLong(i->i.modified));return result;
 }
 private static boolean unchanged(Context c,Uri tree,Item before){
  try{
   Scan s=files(c,tree,0,before.id);
   if(s.eligible.size()!=1)return false;
   Item i=s.eligible.get(0);
   return before.id.equals(i.id)&&before.name.equals(i.name)&&before.size==i.size&&before.modified==i.modified
      &&java.util.Objects.equals(before.mime,i.mime);
  }catch(Exception e){return false;}
 }
 private static String failure(Exception e,String stage){
  Throwable x=e instanceof ExecutionException&&e.getCause()!=null?e.getCause():e;
  if(x instanceof SecurityException)return stage+": 접근 권한을 확인하세요.";
  if(x instanceof TimeoutException||x instanceof SocketTimeoutException)return stage+": 연결 시간이 초과되었습니다. 다시 시도하세요.";
  if(x instanceof ApiException)return stage+": Google 인증 오류 (코드 "+((ApiException)x).getStatusCode()+"). Drive 연결을 확인해 주세요.";
  String m=x.getMessage()==null?"":x.getMessage();
  Matcher h=Pattern.compile("^Drive [가-힣 ]+ 실패 \\(HTTP ([0-9]{3})\\)\\.$").matcher(m);
  if(h.matches()){
   String code=h.group(1);
   if(code.equals("401"))return stage+": 인증 만료 (HTTP 401). Google Drive를 다시 승인해 주세요.";
   if(code.equals("403"))return stage+": Drive 권한/사용량 제한 (HTTP 403).";
   return stage+": Drive 요청 오류 (HTTP "+code+").";
  }
  if(m.equals("검토 파일 정보 불일치")||m.equals("검토 파일 내용 불일치")||m.equals("검토 대상 변경")||m.equals("검토 연결 변경")||m.equals("검토 승인 변경")||m.equals("검토 승인 또는 녹음 정보 불일치")||m.equals("기존 검토 파일 없음"))return stage+": 검토 파일 또는 녹음 변경 감지. 안전을 위해 원음 전송을 중단했습니다.";
  if(m.equals("Google Drive 연결을 다시 승인해 주세요."))return stage+": Google Drive 연결을 다시 승인해 주세요.";
  if(m.equals("기존 Drive 파일의 정보가 다릅니다. 중복 업로드를 하지 않았습니다."))return stage+": 기존 파일 불일치. 중복 업로드를 중지했습니다.";
  if(m.equals("녹음 파일 길이가 바뀌었습니다.")||m.equals("음성 파일의 크기가 바뀌었습니다."))return stage+": 녹음 파일이 아직 변경 중입니다.";
  if(m.equals("비공개 회의 녹음 폴더를 확인하세요. 업로드를 중지했습니다."))return stage+": Drive 폴더 이름·공유 설정을 확인하세요.";
  if(m.equals("선택한 계정과 Drive 계정이 일치하지 않습니다."))return stage+": Google 계정이 일치하지 않습니다.";
  if(m.equals("업로드 세션 만료, 다음 실행에서 다시 시도합니다."))return stage+": 업로드 연결이 만료되어 다음 실행에 재개합니다.";
  if(m.equals("일부 데이터 재개 필요"))return stage+": 일부 데이터 전송 후 재개가 필요합니다.";
  if(m.equals("선택한 파일은 연결된 일반 녹음 폴더의 직접 파일이 아닙니다."))return stage+": 연결한 일반 녹음 폴더의 녹음 1개만 선택하세요.";
  if(m.equals("일반 음성 녹음 폴더만 연결할 수 있습니다."))return stage+": 일반 음성 녹음 폴더만 선택하세요.";
  if(x instanceof InterruptedIOException)return stage+": 작업이 중단되었습니다. 다음 실행에서 확인합니다.";
  return stage+": 작업 실패. 앱의 연결/권한 및 인터넷 상태를 확인하세요.";
 }
 static void run(Context c,BooleanSupplier stop){run(c,stop,false,null);}
 static void run(Context c,BooleanSupplier stop,boolean foreground){run(c,stop,foreground,null);}
 static void run(Context c,BooleanSupplier stop,boolean foreground,String selected){
  boolean locked=false;Scan scan=null;String phase="준비 확인";
  try{
   while(!stop.getAsBoolean()){
    if(LOCK.tryLock(250,TimeUnit.MILLISECONDS)){locked=true;break;}
    if(!foreground)return;
   }
   if(!locked||stop.getAsBoolean())return;
   if(!Settings.migrateReview(c)){Settings.status(c,"업데이트 안전 설정 실패");return;}
   SharedPreferences p=Settings.p(c);
   if(!Settings.ready(c)){Settings.status(c,"녹음 폴더와 Google Drive를 먼저 연결하세요.");return;}
   String email=p.getString("email",""),folder=p.getString("driveFolder","");
   Uri tree=Uri.parse(p.getString("tree",""));long cutoff=p.getLong("cutoff",-1);
   if(cutoff<0){Settings.status(c,"녹음 기준 정보가 없습니다. 일반 녹음 폴더를 다시 선택한 뒤 새 녹음으로 시험하세요.");return;}
   phase="녹음 폴더 읽기";Settings.status(c,phase+" 중…");
   scan=files(c,tree,selected==null?cutoff:0,selected);
   if(stop.getAsBoolean()){Settings.status(c,"동기화 중지\n"+scan.result());return;}
   if(scan.eligible.isEmpty()){
    Settings.status(c,"업로드할 대상 없음\n"+scan.result()+(scan.pending>0?"\n녹음 종료 후 2분 이상 지난 뒤 다시 확인하세요.":""));return;
   }
   String network=NetworkStatus.blocked(c);
   if(network!=null){Settings.status(c,network+"\n"+scan.result());return;}
   phase="Google Drive 승인 확인";Settings.status(c,phase+" 중…\n"+scan.result());
   String token=GoogleAccess.backgroundToken(c,email);
   if(stop.getAsBoolean()){Settings.status(c,"동기화 중지\n"+scan.result());return;}
   phase="Google Drive 폴더 확인";Settings.status(c,phase+" 중…\n"+scan.result());
   DriveClient drive=new DriveClient(token);drive.checkAccount(email);drive.checkFolder(folder);
   long deadline=System.currentTimeMillis()+6*60_000;
   for(Item i:scan.eligible){
    if(stop.getAsBoolean()||System.currentTimeMillis()>deadline||NetworkStatus.blocked(c)!=null)break;
    String key=Policy.sha256(i.id+"\n"+i.size+"\n"+i.modified);
    String mime=i.mime==null||!i.mime.startsWith("audio/")?"application/octet-stream":i.mime;
    String oldTree=tree.toString();
    BooleanSupplier cancelled=()->stop.getAsBoolean()||System.currentTimeMillis()>deadline
      ||NetworkStatus.blocked(c)!=null||!oldTree.equals(p.getString("tree",""))
      ||!folder.equals(p.getString("driveFolder",""))||!email.equals(p.getString("email",""))||cutoff!=p.getLong("cutoff",-1);
    String sk=folder+":"+key, reviewPref="review:"+sk;
    try{
     // The local manifest binding is committed before any network creation and survives restart.
     org.json.JSONObject binding;
     if(!p.contains(reviewPref)){
      if(drive.oldDone(folder,key,p)||drive.completedAudio(folder,key,i.size,p)!=null){scan.duplicate++;continue;}
      String opaque=java.util.UUID.randomUUID().toString().replace("-","");
      String reviewId=drive.reserveReviewId();
      if(!ReviewPolicy.opaque(opaque)||!ReviewPolicy.driveId(reviewId))throw new IOException("검토 파일 ID 확인 실패");
      String body=new org.json.JSONObject().put("schema","recording-review-v1").put("reviewId",opaque)
        .put("displayName",i.name).put("recordedAtEpochMs",i.modified).put("sizeBytes",i.size).toString();
      binding=new org.json.JSONObject().put("opaque",opaque).put("id",reviewId).put("body",body).put("email",email).put("tree",oldTree).put("mime",mime);
      if(!p.edit().putString(reviewPref,binding.toString()).commit())throw new IOException("검토 기록 저장 실패");
     }else binding=new org.json.JSONObject(p.getString(reviewPref,""));
     if(!email.equals(binding.getString("email"))||!oldTree.equals(binding.getString("tree")))throw new IOException("검토 연결 변경");
     String opaque=binding.getString("opaque"), reviewId=binding.getString("id"),body=binding.getString("body");
     if(!ReviewPolicy.opaque(opaque)||!ReviewPolicy.driveId(reviewId))throw new IOException("검토 파일 ID 확인 실패");
     org.json.JSONObject original=new org.json.JSONObject(body);
     if(!"recording-review-v1".equals(original.optString("schema"))||!opaque.equals(original.optString("reviewId"))
       ||!i.name.equals(original.optString("displayName"))||i.modified!=original.optLong("recordedAtEpochMs",-1)
       ||i.size!=original.optLong("sizeBytes",-1)||!mime.equals(binding.optString("mime")))throw new IOException("검토 대상 변경");
     if(p.getBoolean("skipped:"+sk,false)){scan.skipped++;continue;}
     if(p.getBoolean("reviewDone:"+sk,false)){scan.duplicate++;continue;}
     if(cancelled.getAsBoolean())break;
     phase="녹음 정보 확인 요청";Settings.status(c,phase+" 중…\n"+scan.result());
     String remote=drive.reviewName(reviewId,folder,opaque,body);
     if(remote==null){
      // Once successfully observed, never recreate a deleted/missing review.
      if(p.getBoolean("reviewSeen:"+sk,false))throw new IOException("기존 검토 파일 없음");
      drive.createReview(reviewId,folder,opaque,body);
      remote=drive.reviewName(reviewId,folder,opaque,body);
      if(remote==null)throw new IOException("검토 파일 생성 확인 실패");
     }
     if(!p.edit().putBoolean("reviewSeen:"+sk,true).commit())throw new IOException("검토 상태 저장 실패");
     String completed=drive.completedAudio(folder,key,i.size,p);
     ReviewPolicy.State state=ReviewPolicy.state(opaque,remote,completed);
     if(state==ReviewPolicy.State.SKIPPED){
      if(!p.edit().putBoolean("skipped:"+sk,true).commit())throw new IOException("제외 상태 저장 실패");
      scan.skipped++;continue;
     }
     if(state==ReviewPolicy.State.PENDING){scan.waiting++;continue;}
     if(state==ReviewPolicy.State.UPLOADED&&completed!=null){
      p.edit().putBoolean("reviewDone:"+sk,true).commit();scan.duplicate++;continue;
     }
     if(!ReviewPolicy.allowAudio(state,false,unchanged(c,tree,i)))throw new IOException("검토 승인 또는 녹음 정보 불일치");
     if(cancelled.getAsBoolean())break;
     drive.checkAccount(email);drive.checkFolder(folder);
     // Re-read exact immutable manifest and approved filename immediately before any audio.
     if(ReviewPolicy.state(opaque,drive.reviewName(reviewId,folder,opaque,body),completed)!=ReviewPolicy.State.APPROVED)throw new IOException("검토 승인 변경");
     phase="승인된 녹음 업로드";Settings.status(c,phase+" 중…\n"+scan.result());
     if(completed==null){
      if(drive.oldDone(folder,key,p))throw new IOException("기존 업로드 기록 불일치");
      BooleanSupplier guarded=()->cancelled.getAsBoolean()||!unchanged(c,tree,i);
      drive.upload(c.getContentResolver(),DocumentsContract.buildDocumentUriUsingTree(tree,i.id),folder,key,i.name,mime,i.size,p,guarded);
      completed=drive.completedAudio(folder,key,i.size,p);
      if(completed==null)throw new IOException("승인 업로드 확인 실패");
     }
     drive.markReviewUploaded(reviewId,folder,opaque,body,completed);
     if(!p.edit().putBoolean("reviewDone:"+sk,true).commit())throw new IOException("완료 상태 저장 실패");
     scan.uploaded++;
    }catch(Exception e){if(!cancelled.getAsBoolean()){scan.failed++;scan.error=failure(e,phase);Settings.status(c,scan.result());}else break;}
   }
   network=NetworkStatus.blocked(c);
   String prefix=stop.getAsBoolean()?"동기화 중지":network!=null?network:scan.failed>0?"일부 확인 실패 · 다음 실행에서 다시 확인":scan.remaining()>0?"동기화 일부 완료 · 다음 실행에서 이어서 확인":"동기화 확인 완료";
   Settings.status(c,prefix+"\n"+scan.result());
  }catch(Exception e){if(locked)Settings.status(c,failure(e,phase)+(scan==null?"":"\n"+scan.result()));}
  finally{if(locked)LOCK.unlock();}
 }
}
