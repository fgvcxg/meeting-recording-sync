package com.junho.recordingsync;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reconcile persisted JobScheduler constraints after installing a signed update. */
public final class NetworkMigrationReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  if(!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))return;
  if(!SyncJob.reconcileNetwork(context)){
   Settings.status(context,"앱 업데이트 후 네트워크 예약 갱신 실패. 앱을 열어 확인하세요.");
  }
 }
}
