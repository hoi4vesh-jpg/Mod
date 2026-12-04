package com.example.craftassistant.storage;
public final class MotionSteering{
 private MotionSteering(){}
 public static float turn(float yaw,float target,float max){
  float difference=(target-yaw)%360;
  if(difference>=180)difference-=360;if(difference< -180)difference+=360;
  return yaw+Math.max(-max,Math.min(max,difference));
 }
 /** Accept a passed waypoint only while near the straight segment. */
 public static boolean passed(double x,double z,double ax,double az,double bx,double bz){
  double dx=bx-ax,dz=bz-az,len=dx*dx+dz*dz;if(len<.01)return false;
  double along=((x-ax)*dx+(z-az)*dz)/len;
  double lateral=Math.abs((x-ax)*dz-(z-az)*dx)/Math.sqrt(len);
  return along>=1&&along<=1.35&&lateral<.30;
 }
}