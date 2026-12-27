package com.thedims.snowgirl;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.arguments.*;
import static net.minecraft.commands.Commands.*;
import java.util.*;
import java.util.function.BiConsumer;
import com.mojang.brigadier.arguments.LongArgumentType;

@Mod("snowgirl_engine")
public class Engine {
 public record Signal(String op,String id,long tick,List<UUID> cast) implements CustomPacketPayload {
  public Signal { cast=List.copyOf(cast); }
  public Signal(String op,String id,long tick){this(op,id,tick,List.of());}
  static final Type<Signal> TYPE=new Type<>(ResourceLocation.parse("snowgirl_engine:control"));
  static final StreamCodec<RegistryFriendlyByteBuf,Signal> CODEC=StreamCodec.composite(ByteBufCodecs.STRING_UTF8,Signal::op,ByteBufCodecs.STRING_UTF8,Signal::id,ByteBufCodecs.VAR_LONG,Signal::tick,
   net.minecraft.core.UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()),Signal::cast,Signal::new);
  public Type<Signal> type(){return TYPE;}
 }
 private record Key(net.minecraft.server.level.ServerLevel level,String id){}
 private static final class Group {
  final Key key;
  final Signal start;
  final Set<UUID> triggers=new LinkedHashSet<>();
  final Set<UUID> viewers=new HashSet<>();
  Group(Key key){
   this.key=key;
   start=new Signal("play",key.id,key.level.getGameTime()+6);
  }
  void sync(){
   var update=new Signal("cast",start.id,start.tick,List.copyOf(triggers));
   for(var uuid:viewers){
    var viewer=key.level.getServer().getPlayerList().getPlayer(uuid);
    if(viewer!=null)PacketDistributor.sendToPlayer(viewer,update);
   }
  }
 }
 private record Pending(Group group,BiConsumer<ServerPlayer,String> callback,
                        PerformancePermissions.Registry<ServerPlayer>.Ticket ticket){}
 private static final Map<net.minecraft.server.MinecraftServer,PerformancePermissions.Registry<ServerPlayer>> policies=new IdentityHashMap<>();
 private static final Map<UUID,Long> lastStart=new HashMap<>();
 private static PerformancePermissions.Registry<ServerPlayer> policy(net.minecraft.server.MinecraftServer server){
  if(!server.isSameThread())throw new IllegalStateException("Server thread required");
  return policies.computeIfAbsent(server,k->new PerformancePermissions.Registry<>());
 }
 /** 仅由可信服务端代码注册；条件必须核验玩家资格和服务端进度，不能依赖客户端回执。 */
 public static void registerPolicy(net.minecraft.server.MinecraftServer server,String id,PerformancePermissions.Rule<ServerPlayer> rule){
  policy(server).register(id,rule);
  cancelScene(server,id);
 }
 public static void revokePolicy(net.minecraft.server.MinecraftServer server,String id){
  policy(server).revoke(id);
  cancelScene(server,id);
 }
 private static void cancelScene(net.minecraft.server.MinecraftServer server,String id){
  for(var uuid:List.copyOf(sessions.keySet())){
   var key=sessions.get(uuid).group.key;
   if(key.level.getServer()==server&&key.id.equals(id)){
    leave(uuid);
    var player=server.getPlayerList().getPlayer(uuid);
    if(player!=null)PacketDistributor.sendToPlayer(player,new Signal("stop","",0));
   }
  }
 }
 /** 显式受保护入口；独立会话，不继承已播放的群组时间。 */
 public static boolean playAuthorized(ServerPlayer player,String id){
  var level=player.serverLevel();
  var registry=policy(level.getServer());
  var uuid=player.getUUID();
  var group=new Group(new Key(level,id));
  if(group.start.tick<=lastStart.getOrDefault(uuid,Long.MIN_VALUE))return false;
  var ticket=registry.begin(id,player,group.start.tick);
  if(ticket==null)return false;
  leave(uuid);
  lastStart.put(uuid,group.start.tick);
  group.viewers.add(uuid);
  sessions.put(uuid,new Pending(group,Engine::result,ticket));
  String actions=String.join(",",ticket.rule.actions().stream().map(Enum::name).toList());
  PacketDistributor.sendToPlayer(player,new Signal("authorized:"+actions,id,group.start.tick,List.of(uuid)));
  return true;
 }
 private static final class Client {
  static void receive(Signal s){
   if("pack_offer".equals(s.op))PerformancePacks.Client.invite(s);
   else if(s.op.startsWith("authorized:"))PermissionScreen.receiveAuthorized(s);
   else Playback.receive(s);
  }
 }
 private static final Map<Key,Group> groups=new HashMap<>();
 private static final Map<UUID,Pending> sessions=new HashMap<>();
 private static void leave(UUID uuid){
  var pending=sessions.remove(uuid);
  if(pending==null)return;
  var group=pending.group;
  group.viewers.remove(uuid);
  if(group.viewers.isEmpty())groups.remove(group.key,group);
 }
 /** 普通回执只用于通知，不能据此发奖。 */
 public static int play(Collection<ServerPlayer> players,String id,BiConsumer<ServerPlayer,String> callback){
  return play(players.size()==1?players.iterator().next():null,players,id,callback);
 }
 public static int play(ServerPlayer trigger,Collection<ServerPlayer> players,String id,BiConsumer<ServerPlayer,String> callback){
  var changed=new LinkedHashSet<Group>();
  int count=0;
  for(var p:players){
   if(policy(p.serverLevel().getServer()).registered(id))continue;
   count++;
   var group=groups.computeIfAbsent(new Key(p.serverLevel(),id),Group::new);
   if(trigger!=null&&group.triggers.add(trigger.getUUID()))changed.add(group);
   var uuid=p.getUUID();
   if(group.viewers.contains(uuid))continue;
   leave(uuid);
   group.viewers.add(uuid);
   lastStart.merge(uuid,group.start.tick,Math::max);
   sessions.put(uuid,new Pending(group,callback,null));
   PacketDistributor.sendToPlayer(p,group.start);
   changed.add(group);
  }
  changed.forEach(Group::sync);
  return count;
 }
 public Engine(IEventBus bus){
  bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("2").playBidirectional(Signal.TYPE,Signal.CODEC,(s,c)->{
   if(c.flow().isClientbound()){
    Client.receive(s);
   }else if(c.player() instanceof ServerPlayer p&&Set.of("pack_accept","pack_decline").contains(s.op()))PerformancePacks.reply(p,s);
   else if(c.player() instanceof ServerPlayer p && "consent".equals(s.op)){
    var state=sessions.get(p.getUUID());
    if(state!=null&&state.ticket!=null)state.ticket.accept(p,s.id,s.tick);
   }
   else if(c.player() instanceof ServerPlayer p && Set.of("done","skip","error").contains(s.op)){
    var state=sessions.get(p.getUUID());
    if(state!=null&&state.group.start.id.equals(s.id)&&state.group.start.tick==s.tick){
     leave(p.getUUID());
     if(state.ticket!=null){
      if(state.group.key.level!=p.serverLevel()||state.ticket.player!=p)return;
      boolean verified=state.ticket.finish(p,s.id,s.tick,s.op,p.serverLevel().getGameTime());
      if(!verified&&"done".equals(s.op)){result(p,"error");return;}
     }
     state.callback.accept(p,s.op);
    }
   }
  }));
  NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->{
   policies.remove(e.getServer());
   sessions.clear();groups.clear();lastStart.clear();
  });
  NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
   leave(e.getEntity().getUUID());lastStart.remove(e.getEntity().getUUID());
  });
  NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e)->leave(e.getEntity().getUUID()));
  NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e)->{
   var root=literal("cine");
   PerformancePacks.register(root);
   root.then(literal("play").then(argument("scene",ResourceLocationArgument.id()).executes(c->{
    var player=c.getSource().getPlayerOrException();
    return play(player,List.of(player),ResourceLocationArgument.getId(c,"scene").toString(),Engine::result);
   }).then(argument("players",EntityArgument.players()).requires(s->s.hasPermission(2)).executes(c->
    play(c.getSource().getPlayer(),EntityArgument.getPlayers(c,"players"),ResourceLocationArgument.getId(c,"scene").toString(),Engine::result)))));
   for(String op:List.of("pause","resume","stop","skip","reload"))root.then(literal(op).executes(c->{
    var player=c.getSource().getPlayerOrException();
    var pending=sessions.get(player.getUUID());
    if(pending!=null&&pending.ticket!=null&&(op.equals("stop")||op.equals("skip"))){
     leave(player.getUUID());result(player,"skip");
    }
    PacketDistributor.sendToPlayer(player,new Signal(op,"",0));return 1;
   }));
   root.then(literal("seek").then(argument("tick",LongArgumentType.longArg(0L)).executes(c->{PacketDistributor.sendToPlayer(c.getSource().getPlayerOrException(),new Signal("seek","",LongArgumentType.getLong(c,"tick")));return 1;})));
   e.getDispatcher().register(root);
  });
 }
 static void result(ServerPlayer p,String op){p.sendSystemMessage(net.minecraft.network.chat.Component.literal("雪羽："+switch(op){case "done"->"播放完成";case "skip"->"已跳过";default->"播放失败";}));}
}
