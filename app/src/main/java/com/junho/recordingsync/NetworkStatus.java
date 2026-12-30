package com.junho.recordingsync;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
final class NetworkStatus {
 static String blocked(Context c){
  ConnectivityManager manager=c.getSystemService(ConnectivityManager.class);
  if(manager==null)return "인터넷 연결을 확인할 수 없습니다.";
  Network active=manager.getActiveNetwork();
  NetworkCapabilities caps=active==null?null:manager.getNetworkCapabilities(active);
  if(caps==null||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return "인터넷에 연결되지 않았습니다.";
  if(Settings.wifiOnly(c)&&manager.isActiveNetworkMetered())return "Wi-Fi 전용 설정 때문에 현재 모바일 데이터 연결에서는 업로드하지 않습니다.";
  return null;
 }
}
