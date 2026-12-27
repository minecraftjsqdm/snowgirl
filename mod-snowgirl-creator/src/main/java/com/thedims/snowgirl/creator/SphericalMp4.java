package com.thedims.snowgirl.creator;

import java.io.*;
import java.nio.file.Path;

final class SphericalMp4 {
 private SphericalMp4(){}
 // FFmpeg writes the video track first and moov last without +faststart.
 // Only grow the trailing sample description, leaving all media offsets intact.
 static void tag(Path file)throws IOException{
  var data=new ByteArrayOutputStream();
  try(var out=new DataOutputStream(data)){
   out.writeInt(89);out.writeBytes("sv3d");
   out.writeInt(21);out.writeBytes("svhd");out.writeInt(0);out.writeBytes("Snowgirl\0");
   out.writeInt(60);out.writeBytes("proj");
   out.writeInt(24);out.writeBytes("prhd");out.write(new byte[16]);
   out.writeInt(28);out.writeBytes("equi");out.write(new byte[20]);
  }
  try(var f=new RandomAccessFile(file.toFile(),"rw")){
   long start=0,end=f.length();
   for(String name:new String[]{"moov","trak","mdia","minf","stbl","stsd","avc1"}){
    while(true){
     if(end-start<8)throw new IOException("缺少 MP4 节点："+name);
     f.seek(start);long size=Integer.toUnsignedLong(f.readInt());
     byte[] type=new byte[4];f.readFully(type);
     boolean large=size==1;
     if(large)size=f.readLong();
     if(size<(large?16:8)||size>end-start)throw new IOException("无效 MP4 节点");
     if(!name.equals(new String(type,java.nio.charset.StandardCharsets.US_ASCII))){start+=size;continue;}
     if(large||size+data.size()>0xffffffffL||(name.equals("moov")&&start+size!=end))throw new IOException("不支持的 MP4 布局");
     f.seek(start);f.writeInt((int)(size+data.size()));
     end=start+size;start+=name.equals("stsd")?16:8;break;
    }
   }
   byte[] buffer=new byte[65536];
   for(long pos=f.length();pos>end;){
    int n=(int)Math.min(buffer.length,pos-end);pos-=n;
    f.seek(pos);f.readFully(buffer,0,n);f.seek(pos+data.size());f.write(buffer,0,n);
   }
   f.seek(end);f.write(data.toByteArray());
  }
 }
}
