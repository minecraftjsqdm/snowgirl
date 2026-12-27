package com.thedims.snowgirl.creator;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

class BuildingImport {
 record Cell(BlockState state,int version,String nbt){}
 final Map<BlockPos,Cell> cells=new LinkedHashMap<>();
 final Set<String> missing=new LinkedHashSet<>();
 int parts,records,air,unknown,tags,entities,version;
 int minX=Integer.MAX_VALUE,minY=minX,minZ=minX,maxX=Integer.MIN_VALUE,maxY=maxX,maxZ=maxX;
 volatile boolean cancelled;
 private long remaining=256L<<20;
 private final NbtAccounter budget=NbtAccounter.create(1024L<<20);
 static void require(boolean condition,String message){if(!condition)throw new IllegalArgumentException(message);}
 static int coordinate(int n){require(n>=-1000000&&n<=1000000,"坐标越界");return n;}
 void bounds(int x,int y,int z){
  minX=Math.min(minX,coordinate(x));minY=Math.min(minY,coordinate(y));minZ=Math.min(minZ,coordinate(z));
  maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);maxZ=Math.max(maxZ,z);
 }
 void read(Path path)throws IOException{
  require(Files.isRegularFile(path)&&Files.size(path)<=256L<<20,"请选择不超过 256 MiB 的文件");
  String name=path.getFileName().toString().toLowerCase(Locale.ROOT);
  if(name.endsWith(".nbt"))part(Files.newInputStream(path),BlockPos.ZERO);
  else{
   require(name.endsWith(".zip"),"仅支持 NBT 或 MCArch ZIP");
   try(var zip=new ZipFile(path.toFile())){
    require(zip.size()<=20000,"ZIP 条目过多");
    Map<String,ZipEntry> files=new LinkedHashMap<>();Map<String,BlockPos> index=new LinkedHashMap<>();
    var entries=zip.entries();while(entries.hasMoreElements()){
     var e=entries.nextElement();String key=e.getName().replace('\\','/');
     require(files.put(key,e)==null,"ZIP 条目重复");
    }
    for(var e:files.entrySet())if(e.getKey().toLowerCase(Locale.ROOT).endsWith(".tsv")){
     check();String text=new String(bytes(zip.getInputStream(e.getValue()),2<<20),StandardCharsets.UTF_8).replace("\ufeff","");
     String[] rows=text.split("\\R");require(rows.length>0,"空 TSV");
     var columns=Arrays.asList(rows[0].strip().toLowerCase(Locale.ROOT).split("\t"));
     int file=columns.indexOf("文件"),x=columns.indexOf("x"),y=columns.indexOf("y"),z=columns.indexOf("z");
     if(file<0)file=columns.indexOf("file");if(file<0)file=columns.indexOf("path");
     require(file>=0&&x>=0&&y>=0&&z>=0,"TSV 缺少文件或 XYZ 列");
     for(int i=1;i<rows.length;i++){
      if(rows[i].isBlank())continue;String[] a=rows[i].split("\t",-1);require(a.length>=columns.size(),"索引列不完整");
      String key=a[file].strip().replace('\\','/');if(!key.toLowerCase(Locale.ROOT).endsWith(".nbt"))continue;
      if(!files.containsKey(key)){String prefix=e.getKey();int k=prefix.lastIndexOf('/',prefix.lastIndexOf('/')-1);key=prefix.substring(0,k+1)+key;}
      require(files.containsKey(key),"缺少分片："+key);
      BlockPos origin=new BlockPos(coordinate(Integer.parseInt(a[x].strip())),coordinate(Integer.parseInt(a[y].strip())),coordinate(Integer.parseInt(a[z].strip())));
      var old=index.putIfAbsent(key,origin);require(old==null||old.equals(origin),"分片存在冲突坐标");
     }
    }
    require(!index.isEmpty(),"无有效 TSV 索引，旧包请单独导入 NBT");require(index.size()<=2048,"分片超过 2048 个");
    for(var e:index.entrySet()){check();part(zip.getInputStream(files.get(e.getKey())),e.getValue());}
   }
  }
  require(!cells.isEmpty(),"没有可导入的非空气记录");
 }
 private void check()throws InterruptedIOException{if(cancelled)throw new InterruptedIOException();}
 private byte[] bytes(InputStream input,int limit)throws IOException{
  try(input){int cap=(int)Math.min(remaining,limit);byte[] b=input.readNBytes(cap+1);require(b.length<=cap,"解压体积超限");remaining-=b.length;return b;}
 }
 private static int[] triple(CompoundTag tag,String key){var a=tag.getList(key,Tag.TAG_INT);require(a.size()==3,"无效的 "+key);return new int[]{a.getInt(0),a.getInt(1),a.getInt(2)};}
 private void part(InputStream stream,BlockPos origin)throws IOException{
  byte[] data=bytes(stream,64<<20);var input=new ByteArrayInputStream(data);
  CompoundTag root=data.length>1&&data[0]==31&&data[1]==-117?NbtIo.readCompressed(input,budget):NbtIo.read(new DataInputStream(input),budget);
  var size=triple(root,"size");for(int n:size)require(n>0&&n<=4096,"分片尺寸超限");
  bounds(origin.getX(),origin.getY(),origin.getZ());bounds(origin.getX()+size[0]-1,origin.getY()+size[1]-1,origin.getZ()+size[2]-1);
  parts++;version=Math.max(version,root.getInt("DataVersion"));entities+=root.getList("entities",Tag.TAG_COMPOUND).size();
  var palette=root.getList("palette",Tag.TAG_COMPOUND);if(palette.isEmpty())palette=root.getList("palettes",Tag.TAG_LIST).getList(0);
  require(!palette.isEmpty()&&palette.size()<=65536,"无效结构调色板");
  BlockState[] states=new BlockState[palette.size()];for(int i=0;i<states.length;i++)states[i]=state(palette.getCompound(i));
  var blocks=root.getList("blocks",Tag.TAG_COMPOUND);require(root.contains("blocks",Tag.TAG_LIST)&&blocks.size()<=1500000-records,"无方块列表或超过 150 万记录");
  for(int i=0;i<blocks.size();i++){
   if((i&1023)==0)check();var b=blocks.getCompound(i);records++;int n=b.getInt("state");require(b.contains("state",Tag.TAG_INT)&&n>=0&&n<states.length,"无效调色板编号");
   int[] pos=triple(b,"pos");for(int j=0;j<3;j++)require(pos[j]>=0&&pos[j]<size[j],"片内坐标越界");
   var s=states[n];if(s==null)unknown++;else if(s.isAir()||s.is(Blocks.STRUCTURE_VOID)){air++;continue;}
   String snbt="";
   if(b.contains("nbt")){require(b.contains("nbt",Tag.TAG_COMPOUND),"方块实体标签格式错误");tags++;snbt=b.getCompound("nbt").toString();}
   var point=origin.offset(pos[0],pos[1],pos[2]);var cell=new Cell(s,root.getInt("DataVersion"),snbt);
   var previous=cells.putIfAbsent(point,cell);require(previous==null||previous.equals(cell),"重叠分片内容冲突");
  }
 }
 BlockState state(CompoundTag tag){
  String name=tag.getString(tag.contains("Name",Tag.TAG_STRING)?"Name":"id");
  var id=ResourceLocation.tryParse(name.equals("minecraft:iron_chain")?"minecraft:chain":name);
  if(id!=null&&BuiltInRegistries.BLOCK.containsKey(id)){
   var s=BuiltInRegistries.BLOCK.get(id).defaultBlockState();var properties=tag.getCompound(tag.contains("Properties",Tag.TAG_COMPOUND)?"Properties":"properties");
   for(String k:properties.getAllKeys()){
    var prop=s.getBlock().getStateDefinition().getProperty(k);String v=properties.getString(k);
    if(prop==null||prop.getValue(v).isEmpty()){missing.add(name+"["+k+"="+v+"]");return null;}
    s=set(s,prop,v);
   }
   return s;
  }
  missing.add(name);return null;
 }
 private static <T extends Comparable<T>> BlockState set(BlockState s,Property<T> p,String v){return s.setValue(p,p.getValue(v).orElseThrow());}
}
