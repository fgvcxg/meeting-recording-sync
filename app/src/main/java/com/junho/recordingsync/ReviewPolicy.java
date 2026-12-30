package com.junho.recordingsync;
final class ReviewPolicy {
 enum State { PENDING, APPROVED, SKIPPED, UPLOADED, INVALID }
 static boolean opaque(String s){return s!=null&&s.matches("[0-9a-f]{32}");}
 static boolean driveId(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{10,200}");}
 static String name(String opaque,String status){return "recording-review-"+opaque+"-"+status+".json";}
 static State state(String opaque,String actual,String audioId){
  if(!opaque(opaque)||actual==null)return State.INVALID;
  if(actual.equals(name(opaque,"pending")))return State.PENDING;
  if(actual.equals(name(opaque,"approved")))return State.APPROVED;
  if(actual.equals(name(opaque,"skipped")))return State.SKIPPED;
  if(driveId(audioId)&&actual.equals(name(opaque,"uploaded-"+audioId)))return State.UPLOADED;
  return State.INVALID;
 }
 static boolean allowAudio(State s,boolean terminal,boolean unchanged){return s==State.APPROVED&&!terminal&&unchanged;}
}
