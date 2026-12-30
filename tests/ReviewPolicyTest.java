package com.junho.recordingsync;
public class ReviewPolicyTest {
 public static void main(String[] args){
  String id="0123456789abcdef0123456789abcdef", audio="audioDriveId_123";
  test(ReviewPolicy.state(id,ReviewPolicy.name(id,"pending"),null)==ReviewPolicy.State.PENDING);
  test(!ReviewPolicy.allowAudio(ReviewPolicy.State.PENDING,false,true));
  test(ReviewPolicy.allowAudio(ReviewPolicy.state(id,ReviewPolicy.name(id,"approved"),null),false,true));
  test(!ReviewPolicy.allowAudio(ReviewPolicy.State.APPROVED,true,true));
  test(!ReviewPolicy.allowAudio(ReviewPolicy.State.APPROVED,false,false));
  test(!ReviewPolicy.allowAudio(ReviewPolicy.state(id,ReviewPolicy.name(id,"skipped"),null),false,true));
  test(ReviewPolicy.state(id,ReviewPolicy.name(id,"uploaded-"+audio),audio)==ReviewPolicy.State.UPLOADED);
  test(!ReviewPolicy.allowAudio(ReviewPolicy.State.UPLOADED,false,true));
  test(ReviewPolicy.state(id,ReviewPolicy.name(id,"uploaded-"+audio),"wrongDriveId_456")==ReviewPolicy.State.INVALID);
  test(ReviewPolicy.state(id,ReviewPolicy.name("fedcba9876543210fedcba9876543210","approved"),null)==ReviewPolicy.State.INVALID);
  test(ReviewPolicy.state(id,ReviewPolicy.name(id,"approved")+".bak",null)==ReviewPolicy.State.INVALID);
  test(ReviewPolicy.state(id,null,null)==ReviewPolicy.State.INVALID);
  test(ReviewPolicy.state("bad",ReviewPolicy.name("bad","approved"),null)==ReviewPolicy.State.INVALID);
  System.out.println("13 review policy checks passed");
 }
 static void test(boolean pass){if(!pass)throw new AssertionError();}
}
