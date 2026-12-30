package com.junho.recordingsync;
import android.accounts.Account;
import android.content.Context;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

final class GoogleAccess {
 static final String SCOPE="https://www.googleapis.com/auth/drive.file";
 static AuthorizationRequest request(String email){
  return AuthorizationRequest.builder().setAccount(new Account(email,"com.google"))
    .setRequestedScopes(Collections.singletonList(new Scope(SCOPE))).build();
 }
 static String token(AuthorizationResult r) throws Exception {
  if(r.hasResolution() || r.getAccessToken()==null || !r.getGrantedScopes().contains(SCOPE))throw new Exception("Google Drive 연결을 다시 승인해 주세요.");
  return r.getAccessToken();
 }
 static String backgroundToken(Context c,String email)throws Exception{
  return token(Tasks.await(Identity.getAuthorizationClient(c).authorize(request(email)),30,TimeUnit.SECONDS));
 }
}
