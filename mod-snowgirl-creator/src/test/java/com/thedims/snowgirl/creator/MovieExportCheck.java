package com.thedims.snowgirl.creator;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import com.thedims.snowgirl.creator.MovieExport.*;

public final class MovieExportCheck {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static void run(String... args)throws Exception{
  var cmd=new ArrayList<>(List.of(System.getProperty("snowgirl.ffmpeg","ffmpeg"),"-nostdin","-v","error"));
  Collections.addAll(cmd,args);
  var p=new ProcessBuilder(cmd).inheritIO().start();
  try{check(p.waitFor(20,TimeUnit.SECONDS)&&p.exitValue()==0);}finally{p.destroyForcibly();}
 }
 public static void main(String[] args)throws Exception{
  var clock=new Clock(new Options(7,27,64,48,20,true,true),1);
  check(clock.frames==20&&clock.tick(0)==7&&clock.tick(19)==26&&clock.millis(12)==250);
  var fast=new Clock(new Options(10,31,64,48,30,false,true),2);
  check(fast.frames==16&&fast.tick(15)==30&&fast.millis(20)==250);
  var slow=new Clock(new Options(0,10,64,48,60,false,false),.5f);
  check(slow.frames==60&&slow.tick(5)==0&&slow.tick(6)==1&&slow.tick(59)==9);
  try{slow.tick(60);throw new AssertionError();}catch(IndexOutOfBoundsException expected){}
  try{new Clock(new Options(1,1,64,48,20,true,true),1);throw new AssertionError();}catch(IllegalArgumentException expected){}
  var dir=Files.createTempDirectory("snowgirl-movie-");
  var tone=dir.resolve("tone.ogg");
  run("-f","lavfi","-i","sine=frequency=440:duration=0.25",tone.toString());
  for(boolean audio:new boolean[]{false,true}){
   Path movie=dir.resolve(audio+".mp4"),log=dir.resolve(audio+".log"),raw=dir.resolve(audio+".rgb");
   var proc=Encoder.encode(clock,32,24,audio?List.of(new Audio(tone,250),new Audio(tone,600)):List.of(),movie,log);
   try{
    try(var pipe=proc.getOutputStream()){
     byte[] frame=new byte[32*24*4];
     for(int i=0;i<clock.frames;i++){
      for(int j=0;j<frame.length;j+=4)frame[j]=(byte)(i*12);
      pipe.write(frame);
     }
    }
    if(!proc.waitFor(20,TimeUnit.SECONDS)||proc.exitValue()!=0)throw new AssertionError(Files.readString(log));
   }finally{proc.destroyForcibly();}
   run("-i",movie.toString(),"-map","0:v","-fps_mode","passthrough","-pix_fmt","rgb24","-f","rawvideo",raw.toString());
   byte[] rgb=Files.readAllBytes(raw);
   check(rgb.length==64*48*3*20&&Byte.toUnsignedInt(rgb[0])<10&&Byte.toUnsignedInt(rgb[rgb.length-3])>210);
   if(audio){
    var pcm=dir.resolve("sound.pcm");
    run("-i",movie.toString(),"-map","0:a","-ac","1","-ar","48000","-f","s16le",pcm.toString());
    byte[] bytes=Files.readAllBytes(pcm);
    check(bytes.length>=96000&&Arrays.equals(bytes,0,16000,new byte[16000],0,16000));
    check(!Arrays.equals(bytes,30000,40000,new byte[10000],0,10000));
   }
  }
  System.out.println("MovieExportCheck OK: "+dir);
 }
}
