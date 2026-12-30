package com.junho.recordingsync;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
 private static final int PICK=501, AUTH=502, PICK_ONE=503;
 private SharedPreferences p;
 private TextView sourceLabel,driveLabel,stateLabel,statusLabel;
 private Button auth,select,auto,manual,past,one;
 private EditText email;
 private Switch wifi;
 private boolean busy=false;
 private boolean manualRunning=false;
 private AtomicBoolean manualStop;
 private String pending="";
 private final Handler refreshHandler=new Handler(Looper.getMainLooper());
 private final Runnable refreshTick=new Runnable(){public void run(){refreshState();refreshHandler.postDelayed(this,2000);}};
 private final int navy=Color.rgb(23,59,102), teal=Color.rgb(19,123,145), muted=Color.rgb(70,84,103), dark=Color.rgb(21,37,56);
 @Override public void onCreate(Bundle state){
  super.onCreate(state);p=Settings.p(this);
  if(!SyncJob.reconcileNetwork(this))Settings.status(this,"네트워크 예약 갱신에 실패했습니다. 자동 동기화를 다시 시작해 주세요.");
  if(state!=null)pending=state.getString("pending","");
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(20),dp(20),dp(24));scroll.addView(root);
  title(root,"회의녹음 동기화",29,navy);desc(root,"삼성 일반 음성 녹음 → 나만의 Google Drive");
  stateLabel=title(root,"설정 필요",20,teal);
  LinearLayout card1=card(root);title(card1,"1  삼성 음성 녹음 폴더",19,dark);
  sourceLabel=label(card1,"아직 선택하지 않았습니다.",15,muted);
  desc(card1,"내장 메모리 → Recordings → Voice Recorder만 선택하세요. 통화 녹음 폴더와 하위 폴더는 읽지 않습니다.");
  select=button(card1,"일반 녹음 폴더 선택",this::pickFolder);
  past=button(card1,"이전 녹음 1개 확인 요청",this::pickOne);
  desc(card1,"업데이트 또는 연결 이후 새 일반 녹음의 목록만 전송합니다.");
  LinearLayout card2=card(root);title(card2,"2  Google Drive 연결",19,dark);
  driveLabel=label(card2,"연결 안 됨",15,muted);
  desc(card2,"휴대폰에 등록된 Google 계정 이메일을 입력하세요. 앱은 비공개 '회의 녹음' 폴더에 파일명·날짜·크기만 먼저 보냅니다.");
  email=new EditText(this);email.setSingleLine();email.setHint("example@gmail.com");email.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);email.setText(p.getString("email",""));card2.addView(email);
  auth=button(card2,"Google Drive 연결 / 재승인",this::authorize);
  LinearLayout card3=card(root);title(card3,"3  자동 동기화",19,dark);
  wifi=new Switch(this);wifi.setText("Wi-Fi 등 정액 네트워크에서만");wifi.setChecked(Settings.wifiOnly(this));card3.addView(wifi);
  wifi.setOnCheckedChangeListener((b,checked)->{
   Settings.setWifiOnly(this,checked);
   if(!SyncJob.reconcileNetwork(this))Settings.status(this,"네트워크 예약 갱신에 실패했습니다.");
  });
  desc(card3,"기본값은 Wi-Fi/모바일 데이터 모두 허용입니다. 데이터 사용량이 걱정되면 위의 옵션을 켜세요.\n자동 동기화 시작을 누르면 Android가 약 15분 간격으로 확인합니다. 절전 설정에 따라 지연될 수 있습니다. 지금 동기화는 앱이 화면에 있는 동안 직접 실행합니다.");
  auto=button(card3,"자동 동기화 시작",this::toggleAuto);
  manual=button(card3,"지금 동기화",this::manual);
  one=button(card3,"녹음 1개만 선택하여 확인 요청",this::pickOne);
  desc(card3,"선택한 일반 녹음 1개의 정보만 먼저 전송합니다. 승인된 녹음만 음성 파일을 업로드합니다.");
  statusLabel=label(card3,"실행 이력 없음",15,muted);statusLabel.setPadding(0,dp(10),0,0);
  desc(root,"원본 삭제·이동 없음 · 기존 Drive 음성 수정 없음\n녹음 종료 2분 후부터 확인 요청 대상 · 처음 1회 Google 승인 필요\n앱을 강제 종료하거나 폴더 권한을 취소하면 동기화가 중단될 수 있습니다.");
  if(android.os.Build.VERSION.SDK_INT>=35){
   getWindow().setDecorFitsSystemWindows(false);
   scroll.setOnApplyWindowInsetsListener((v,ins)->{
    android.graphics.Insets bars=ins.getInsets(android.view.WindowInsets.Type.systemBars());
    root.setPadding(dp(20)+bars.left,dp(20)+bars.top,dp(20)+bars.right,dp(24)+bars.bottom);
    return ins;
   });
  }
  setContentView(scroll);refreshState();
 }
 private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
 private TextView title(LinearLayout p,String s,int sp,int color){TextView t=label(p,s,sp,color);t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setPadding(0,0,0,dp(8));return t;}
 private TextView label(LinearLayout p,String s,int sp,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);p.addView(t);return t;}
 private void desc(LinearLayout p,String s){TextView t=label(p,s,14,muted);t.setLineSpacing(dp(2),1);t.setPadding(0,dp(4),0,dp(10));}
 private LinearLayout card(LinearLayout p){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(16),dp(16),dp(16),dp(16));GradientDrawable d=new GradientDrawable();d.setColor(Color.WHITE);d.setCornerRadius(dp(16));d.setStroke(dp(1),Color.rgb(224,232,242));v.setBackground(d);
  LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);l.topMargin=dp(12);l.bottomMargin=dp(6);p.addView(v,l);return v;}
 private Button button(LinearLayout p,String s,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(15);GradientDrawable d=new GradientDrawable();d.setColor(teal);d.setCornerRadius(dp(8));b.setBackground(d);b.setPadding(dp(12),dp(12),dp(12),dp(12));
  LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(7);l.bottomMargin=dp(3);p.addView(b,l);b.setOnClickListener(v->action.run());return b;}
 private void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private void pause(){if(manualStop!=null)manualStop.set(true);p.edit().putBoolean("auto",false).apply();SyncJob.pause(this);}
 private void refreshState(){
  if(p==null || stateLabel==null)return;
  boolean folder=Settings.folderValid(p.getString("tree","")),ready=Settings.ready(this),running=p.getBoolean("auto",false);
  sourceLabel.setText(folder?"일반 녹음 폴더 연결됨":"아직 선택하지 않았습니다.");
  driveLabel.setText(p.getBoolean("authReady",false)?"연결됨 · "+p.getString("email","")+"\n회의 녹음 (비공개)":"연결 안 됨");
  stateLabel.setText(running?"●  자동 동기화 사용 중":ready?"●  동기화 준비 완료":"○  설정 필요");
  auto.setText(running?"자동 동기화 중지":"자동 동기화 시작");
  boolean idle=!busy&&!manualRunning;
  auto.setEnabled(!busy&&((ready&&!manualRunning)||running));manual.setEnabled(!busy&&(ready||manualRunning));
  manual.setText(manualRunning?"직접 동기화 중지":"지금 동기화");
  auth.setEnabled(idle);select.setEnabled(idle);past.setEnabled(idle&&ready);email.setEnabled(idle);wifi.setEnabled(idle);one.setEnabled(idle&&ready);
  for(Button b:new Button[]{auto,manual,auth,select,past,one})b.setAlpha(b.isEnabled()?1f:.45f);
  long last=p.getLong("last",0);String status=p.getString("status","실행 이력 없음");
  statusLabel.setText(status+(last>0?"\n"+new SimpleDateFormat("MM/dd HH:mm",Locale.KOREA).format(new Date(last)):""));
 }
 @Override protected void onResume(){super.onResume();refreshHandler.removeCallbacks(refreshTick);refreshHandler.post(refreshTick);}
 @Override protected void onPause(){super.onPause();refreshHandler.removeCallbacks(refreshTick);}
 @Override protected void onStop(){if(manualRunning&&manualStop!=null)manualStop.set(true);super.onStop();}
 @Override protected void onSaveInstanceState(Bundle b){b.putString("pending",pending);super.onSaveInstanceState(b);}
 private void pickFolder(){
  Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
  intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  try{intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Recordings/Voice Recorder"));}catch(Exception ignored){}
  startActivityForResult(intent,PICK);
 }
 private void pickOne(){
  if(!Settings.ready(this)||busy||manualRunning)return;
  Uri tree=Uri.parse(p.getString("tree",""));
  Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
  intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
  intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","application/octet-stream"});
  intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri(tree.getAuthority(),DocumentsContract.getTreeDocumentId(tree)));
  startActivityForResult(intent,PICK_ONE);
 }
 private void authorize(){
  String selected=email.getText().toString().trim();
  if(!android.util.Patterns.EMAIL_ADDRESS.matcher(selected).matches()){message("휴대폰에 로그인한 Google 계정 이메일을 입력하세요.");return;}
  pause();p.edit().putBoolean("authReady",false).apply();busy=true;refreshState();pending=selected;
  Identity.getAuthorizationClient(this).authorize(GoogleAccess.request(selected))
   .addOnSuccessListener(r->{if(r.hasResolution()){try{startIntentSenderForResult(r.getPendingIntent().getIntentSender(),AUTH,null,0,0,0);}catch(Exception e){authorizationError("Google 승인 화면을 열 수 없습니다.");}}else finishAuth(r);})
   .addOnFailureListener(e->authorizationError("Google 연결 실패. Google Cloud의 Android OAuth 등록 및 계정을 확인하세요."));
 }
 private void authorizationError(String status){busy=false;p.edit().putBoolean("authReady",false).apply();Settings.status(this,status);refreshState();message(status);}
 private void finishAuth(AuthorizationResult result){
  final String selected=pending;busy=true;refreshState();
  new Thread(()->{
   try{
    DriveClient d=new DriveClient(GoogleAccess.token(result));d.checkAccount(selected);String folder=d.ensurePrivateFolder();
    p.edit().putString("email",selected).putString("driveFolder",folder).putBoolean("authReady",true).commit();
    Settings.status(this,"Google Drive 연결 완료 · 자동 동기화를 시작하세요.");
    runOnUiThread(()->{busy=false;refreshState();message("비공개 회의 녹음 폴더 연결 완료");});
   }catch(Exception e){runOnUiThread(()->authorizationError("Google Drive 폴더 연결 실패. OAuth 등록, 계정, Drive API를 확인하세요."));}
  },"drive-authorize").start();
 }
 @Override protected void onActivityResult(int req,int result,Intent data){
  super.onActivityResult(req,result,data);
  if(req==PICK&&result==RESULT_OK&&data!=null){
   Uri u=data.getData();
   if(u==null||!Settings.folderValid(u.toString())){message("통화 녹음이나 상위 폴더는 연결할 수 없습니다. Recordings/Voice Recorder만 선택하세요.");return;}
   try{
    getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);
    pause();
    if(!u.toString().equals(p.getString("tree",""))||!p.contains("cutoff"))p.edit().putString("tree",u.toString()).putLong("cutoff",System.currentTimeMillis()).commit();
    Settings.status(this,"녹음 폴더 연결 완료 · 새 녹음부터 동기화");refreshState();
   }catch(Exception e){message("녹음 폴더 읽기 권한을 설정하지 못했습니다.");}
  }else if(req==PICK_ONE&&result==RESULT_OK&&data!=null){
   try{
    Uri chosen=data.getData(),tree=Uri.parse(p.getString("tree",""));
    if(chosen==null||!tree.getAuthority().equals(chosen.getAuthority())||!Settings.folderValid(tree.toString()))throw new IllegalArgumentException();
    String id=DocumentsContract.getDocumentId(chosen);
    if(!Policy.directChild(DocumentsContract.getTreeDocumentId(tree),id))throw new IllegalArgumentException();
    // Only use the persisted, already-authorized tree to read the chosen file, never other picker paths.
    startForegroundSync(id);
   }catch(Exception e){message("연결한 일반 음성 녹음 폴더 안의 녹음 파일 1개만 선택하세요.");}
  }else if(req==AUTH){
   if(result!=RESULT_OK||data==null){authorizationError("Google 연결을 취소했습니다.");return;}
   try{finishAuth(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data));}
   catch(ApiException e){authorizationError("Google 연결 실패. OAuth 등록과 계정 설정을 확인하세요.");}
  }
 }
 private void toggleAuto(){
  if(p.getBoolean("auto",false)){pause();Settings.status(this,"자동 동기화 중지됨");refreshState();return;}
  if(!Settings.ready(this)){message("녹음 폴더와 Google Drive를 먼저 연결하세요.");return;}
  p.edit().putBoolean("auto",true).apply();boolean ok=SyncJob.schedule(this,false,Settings.wifiOnly(this));
  if(!ok){p.edit().putBoolean("auto",false).apply();Settings.status(this,"자동 예약에 실패했습니다.");}
  else{Settings.status(this,"자동 확인 예약 완료 · 첫 동기화를 직접 시작합니다.");startForegroundSync();}
  refreshState();
 }
 private void manual(){
  if(manualRunning){
   if(manualStop!=null)manualStop.set(true);
   Settings.status(this,"직접 동기화 중지 요청 · 진행 중인 전송 구간 종료 후 정지");refreshState();return;
  }
  if(Settings.ready(this))startForegroundSync();
 }
 private void startForegroundSync(){startForegroundSync(null);}
 private void startForegroundSync(String selected){
  if(manualRunning||busy||!Settings.ready(this))return;
  manualRunning=true;AtomicBoolean cancellation=new AtomicBoolean(false);manualStop=cancellation;
  Settings.status(this,"직접 동기화 시작 · 다른 동기화가 진행 중이면 완료를 기다립니다.");refreshState();
  android.content.Context app=getApplicationContext();
  new Thread(()->{try{SyncEngine.run(app,cancellation::get,true,selected);}
   finally{runOnUiThread(()->{if(manualStop==cancellation){manualRunning=false;manualStop=null;refreshState();}});}
  },"recording-sync-manual").start();
 }
}
