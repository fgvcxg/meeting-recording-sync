package com.junho.recordingsync;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SyncJob extends JobService {
 static final int PERIODIC=75, ONCE=76;
 private final ConcurrentHashMap<Integer,AtomicBoolean> stopped=new ConcurrentHashMap<>();
 private static int networkType(boolean wifi){return wifi?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY;}
 static boolean schedule(Context c,boolean now,boolean wifi){
  JobInfo.Builder b=new JobInfo.Builder(now?ONCE:PERIODIC,new ComponentName(c,SyncJob.class))
    .setRequiredNetworkType(networkType(wifi));
  if(!now)b.setPeriodic(15*60_000L).setPersisted(true);
  if(now)b.setMinimumLatency(1000).setBackoffCriteria(30_000,JobInfo.BACKOFF_POLICY_LINEAR);
  return c.getSystemService(JobScheduler.class).schedule(b.build())==JobScheduler.RESULT_SUCCESS;
 }
 // Reconcile only missing/mismatched jobs, so ordinary app launches do not postpone a matched periodic job.
 static boolean reconcileNetwork(Context c){
  if(!Settings.migrateReview(c))return false;
  boolean wifi=Settings.wifiOnly(c);int required=networkType(wifi);
  JobScheduler j=c.getSystemService(JobScheduler.class);boolean ok=true;
  JobInfo periodic=j.getPendingJob(PERIODIC);
  if(Settings.p(c).getBoolean("auto",false)&&Settings.ready(c)){
   if(periodic==null||periodic.getNetworkType()!=required)ok=schedule(c,false,wifi);
  }
  JobInfo once=j.getPendingJob(ONCE);
  if(once!=null&&Settings.ready(c)&&once.getNetworkType()!=required)ok=schedule(c,true,wifi)&&ok;
  return ok;
 }
 static void pause(Context c){
  JobScheduler j=c.getSystemService(JobScheduler.class);j.cancel(PERIODIC);j.cancel(ONCE);
 }
 @Override public boolean onStartJob(JobParameters params){
  int id=params.getJobId(); AtomicBoolean s=new AtomicBoolean(false);stopped.put(id,s);
  new Thread(()->{
   if(id==ONCE || Settings.p(this).getBoolean("auto",false))SyncEngine.run(this,s::get);
   if(stopped.remove(id,s)&&!s.get())jobFinished(params,false);
  },"recording-sync-job").start();return true;
 }
 @Override public boolean onStopJob(JobParameters params){
  AtomicBoolean s=stopped.remove(params.getJobId());if(s!=null)s.set(true);
  return params.getJobId()==PERIODIC && Settings.p(this).getBoolean("auto",false);
 }
}
