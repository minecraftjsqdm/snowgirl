package com.thedims.snowgirl.creator;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import static com.thedims.snowgirl.creator.BuildingImport.require;

final class BuildingAI {
 private static final String RULES="仅输出建筑数据，每行一种操作：fill 或 wall，后接 x1 y1 z1 x2 y2 z2 方块名，空格分隔。wall 是四面外墙。用户的舞台 X 横向、Y 纵深、Z 高度，输出字段分别对应 x、z、y。坐标整数 -64 到 64，从小到大。最多64行，总包围体积不超过32768。仅用 stone、oak_planks、oak_log、glass、stone_bricks、bricks、white_concrete、cobblestone。禁止说明、代码围栏或命令。";
 private static final Pattern ROW=Pattern.compile("(fill|wall)(?: -?[0-9]{1,2}){6} (?:minecraft:)?(stone|oak_planks|oak_log|glass|stone_bricks|bricks|white_concrete|cobblestone)");
 static void generate(BuildingImport out,Path root,String text)throws Exception{
  var profiles=AgentClient.Profiles.read(root.resolve("config/snowgirl-agent.json"));
  require(profiles.selected()>=0&&!out.cancelled,"请先配置助手");
  String reply=AgentClient.send(profiles.models().get(profiles.selected()),RULES,List.of(),text,null);
  require(reply.length()<=8192,"草稿过长");String[] rows=reply.strip().split("\\R");require(rows.length<=64,"操作过多");
  int budget=32768;
  for(String row:rows){
   var match=ROW.matcher(row);require(!out.cancelled&&match.matches(),"仅接受白名单建筑操作");
   String[] fields=row.split(" ");int[] n=new int[6];int volume=1;
   for(int i=0;i<6;i++){
    n[i]=Integer.parseInt(fields[i+1]);require(Math.abs(n[i])<=64,"超出选区");
    if(i>=3){require(n[i]>=n[i-3],"无效范围");volume*=1+n[i]-n[i-3];}
   }
   budget-=volume;require(budget>=0,"建筑超限");
   var state=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("minecraft:"+match.group(2))).defaultBlockState();
   out.bounds(n[0],n[1],n[2]);out.bounds(n[3],n[4],n[5]);out.parts++;
   boolean wall=match.group(1).equals("wall");
   for(int x=n[0];x<=n[3];x++)for(int y=n[1];y<=n[4];y++)for(int z=n[2];z<=n[5];z++){
    if(wall&&x!=n[0]&&x!=n[3]&&z!=n[2]&&z!=n[5])continue;
    out.cells.put(new BlockPos(x,y,z),new BuildingImport.Cell(state,net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion(),""));out.records++;
   }
  }
 }
}
