package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.LogicGraph;
import com.thedims.snowgirl.LogicGraph.*;
import java.util.*;

/** Each lesson owns its nodes. Fixed data inputs are folded into the cards. */
final class GraphLesson {
 record Card(Node node,int column,int y,List<Port> inputs,List<Port> outputs) {}
 record Wire(Link link,String hint) {}
 record Trial(String prompt,int tick,Map<String,Value> context,List<String> expected,String choose,String after) {}
 final List<Card> cards=new ArrayList<>();
 final List<Wire> wires=new ArrayList<>();
 final List<Trial> trials=new ArrayList<>();
 private final List<Node> nodes=new ArrayList<>();
 private final List<Link> fixed=new ArrayList<>();
 final List<Link> connected=new ArrayList<>();
 final Map<Port,String> presets=new HashMap<>();
 String title,boundary;
 int columns;

 GraphLesson(int route,int level){
  switch(route*10+level){
   case 32->event();
   case 40->basics();
   case 41->conditions();
   case 42->physics();
   case 50->speech();
   case 51->answers();
   case 52->endings();
   default->throw new IllegalArgumentException("未知积木课程");
  }
 }
 int count(){return wires.size()+trials.size();}
 LogicGraph graph(){
  var links=new ArrayList<>(fixed);links.addAll(connected);
  return new LogicGraph(nodes,links);
 }
 record Pulse(String node,Link link,String label,boolean fault) {
  Pulse(String node,Link link,String label){this(node,link,label,false);}
 }
 record Run(List<Pulse> path,List<Effect> options,String error) {}
 private static Run fail(String message){return new Run(List.of(),List.of(),message);}

 Run execute(Trial trial,Effect selected){
  var graph=graph();
  if(trial.expected.isEmpty()){
   Link missing=connected.getLast();
   var links=new ArrayList<>(graph.links());links.remove(missing);
   var result=new LogicGraph(nodes,links).advance(trial.tick,1,trial.context);
   if(result.errors().size()!=1||!result.errors().getFirst().code().equals("UNBOUND_INPUT")
     ||!result.errors().getFirst().location().equals(missing.to().toString()))return fail("未定位到预期的缺失输入。");
   return new Run(List.of(new Pulse(missing.to().owner(),missing,"UNBOUND_INPUT：交还缺少 track；下次运行恢复连线。",true)),List.of(),null);
  }
  Set<String> roots=new HashSet<>();
  if(selected!=null){
   if(selected.op()!=Op.END_ANSWER)roots.add(selected.node());
   if(selected.op()==Op.SCRIPT_ANSWER)for(Node n:nodes)
    if(n.op()==Op.EVENT&&n.key().equals(selected.scriptId().raw()))roots.add(n.id());
  }
  boolean scan=selected==null&&nodes.stream().noneMatch(n->n.op()==Op.TICK&&n.tick()==-1);
  Result result=selected==null?graph.advance(scan?0:trial.tick,scan?trial.tick+1:1,trial.context):graph.follow(selected,trial.context);
  if(!result.success())return fail(result.errors().getFirst().code()+"："+result.errors().getFirst().location());
  List<String> expected=selected==null?trial.expected:trial.after==null?List.of():List.of(trial.after);
  if(result.effects().stream().anyMatch(e->e.tick()!=trial.tick)||
     !result.effects().stream().map(Effect::node).sorted().toList().equals(expected.stream().sorted().toList()))
   return fail("触发刻或输出与目标不同，请核对执行口及事件 ID。");
  var path=new ArrayList<Pulse>();
  var visited=new HashSet<String>();
  if(selected!=null){
   visited.add(selected.node());
   path.add(new Pulse(selected.node(),null,selected.op()==Op.END_ANSWER?"对话结束":"选择「"+selected.value().raw()+"」"));
  }
  for(Effect effect:result.effects()){
   trace(graph,trial,effect.node(),roots,visited,path);
   String text=effect.node()+"："+effect.value().raw();
   if(effect.op()==Op.BUBBLE)text="角色 "+effect.actor()+" 的气泡："+effect.value().raw();
   if(effect.scriptId()!=null)text+="  /  ID："+effect.scriptId().raw();
   if((effect.op()==Op.PHYSICS_START||effect.op()==Op.PHYSICS_STOP)&&!effect.value().equals(Value.object("冰箱")))return fail("轨道 ID 不匹配。");
   path.add(new Pulse(effect.node(),null,text));
  }
  return new Run(path,result.effects().stream().filter(Effect::blocks).toList(),null);
 }
 // Trace only dependencies of actual effects. The two endings share one flow input.
 private void trace(LogicGraph graph,Trial trial,String node,Set<String> roots,Set<String> visited,List<Pulse> path){
  if(!visited.add(node))return;
  if(roots.contains(node)){
   path.add(new Pulse(node,null,"匹配 "+node));return;
  }
  for(Link link:connected){
   if(!link.to().owner().equals(node))continue;
   Port from=link.from();
   if(from.type()==Type.FLOW&&connected.stream().filter(l->l.to().equals(link.to())).count()>1&&!visited.contains(from.owner()))continue;
   trace(graph,trial,from.owner(),roots,visited,path);
   String value=from.type()==Type.FLOW?"执行":graph.evaluate(from,trial.tick,trial.context).raw().toString();
   path.add(new Pulse(node,link,from+"  →  "+link.to()+"    "+value));
  }
  if(nodes.stream().anyMatch(n->n.id().equals(node)&&n.op()==Op.TICK))path.add(new Pulse(node,null,"触发第 "+trial.tick+" 刻"));
 }
 private Node card(int column,int y,Node n){
  nodes.add(n);columns=Math.max(columns,column+1);
  cards.add(new Card(n,column,y,n.ports().stream().filter(Port::input).toList(),
    n.ports().stream().filter(p->!p.input()).toList()));
  return n;
 }
 private Node action(int column,int y,String name,Op op,String text){
  Node n=card(column,y,new Node(name,op));
  if(text!=null)preset(n,"text",Value.text(text));
  return n;
 }
 private void preset(Node target,String input,Value value){
  Node source=Node.constant(target.id()+"."+input,value);nodes.add(source);
  fixed.add(source.to("value",target,input));presets.put(target.port(input),value.raw().toString());
 }
 private void wire(Node a,String out,Node b,String in,String hint){wires.add(new Wire(a.to(out,b,in),hint));}
 private void flow(Node a,Node b,String hint){wire(a,"next",b,"in",hint);}
 private void basics(){
  title="节点与两种线";boundary="蓝色执行线决定何时运行，青色数据线提供内容。";
  Node t=card(0,14,Node.at("第20刻",20));
  Node text=card(0,102,Node.constant("文字：初雪",Value.text("初雪")));
  Node show=action(1,54,"字幕",Op.SUBTITLE,null);
  flow(t,show,"点节点右边的 next，再点字幕左边的 in，设定触发时机。");
  wire(text,"value",show,"text","把文字值传给字幕。刻数是数字，不能接入文字口。");
  trials.add(new Trial("运行到第20刻，检查字幕内容。",20,Map.of(),List.of("字幕"),null,null));
 }
 private void conditions(){
  title="取反与刻数门槛";boundary="课堂注入布尔键 lock；实机默认上下文为空。灰色口已预填。";
  Node t=card(0,16,new Node("每刻",Op.TICK));
  Node lock=card(0,106,Node.context("锁 lock","lock",Type.BOOLEAN));
  Node ge=card(1,40,new Node("刻数 ≥",Op.GE));preset(ge,"b",Value.number(20));
  Node not=card(1,106,new Node("取反",Op.NOT));
  Node both=card(2,64,new Node("同时满足",Op.AND));
  Node branch=card(3,38,new Node("条件分支",Op.BRANCH));
  Node yes=action(4,8,"开放字幕",Op.SUBTITLE,"开放");
  Node no=action(4,96,"关闭字幕",Op.SUBTITLE,"关闭");
  wire(lock,"value",not,"a","取反 lock：未上锁时得到真。");
  wire(t,"tick",ge,"a","读取当前刻，与预填的 20 比较。");
  wire(ge,"value",both,"a","把刻数达标接入第一个布尔口。");
  wire(not,"value",both,"b","同时要求未上锁。此处与节点由课堂预置。");
  wire(both,"value",branch,"condition","用合并后的布尔值选择分支。");
  flow(t,branch,"把每刻事件的执行口接入分支。");
  wire(branch,"yes",yes,"in","条件为真时显示开放。");
  wire(branch,"no",no,"in","条件为假时显示关闭。");
  trials.add(new Trial("第19刻，lock=假：检查时间门槛。",19,Map.of("lock",Value.bool(false)),List.of(no.id()),null,null));
  trials.add(new Trial("第20刻，lock=真：检查取反结果。",20,Map.of("lock",Value.bool(true)),List.of(no.id()),null,null));
  trials.add(new Trial("第20刻，lock=假：检查两个条件同时成立。",20,Map.of("lock",Value.bool(false)),List.of(yes.id()),null,null));
 }
 private void physics(){
  title="物理接管与交还";boundary="只验证指令，不模拟刚体。实机先为唯一命名的轨道配置物理。";
  Node t=card(0,6,Node.at("第4刻",4));
  Node box=card(0,110,Node.constant("轨道：冰箱",Value.object("冰箱")));
  Node take=action(1,10,"物理接管",Op.PHYSICS_START,null);
  Node wait=action(2,10,"等待继续",Op.WAIT,null);
  Node stop=action(3,10,"交还时间轴",Op.PHYSICS_STOP,null);
  flow(t,take,"第4刻发出接管指令。");
  wire(box,"value",take,"track","用对象 ID 指定轨道。普通文字与对象 ID 类型不同。");
  flow(take,wait,"接管后暂停，等待确认。");
  flow(wait,stop,"确认后恢复时间轴控制。");
  wire(box,"value",stop,"track","交还同一条轨道，补齐必需的 track 输入口。");
  trials.add(new Trial("错误实验：临时断开交还的 track，运行检查缺失输入。",4,Map.of(),List.of(),null,null));
  trials.add(new Trial("恢复 track，运行后点继续，核对接管和交还的对象。",4,Map.of(),List.of(take.id(),wait.id()),wait.id(),stop.id()));
 }
 private void speech(){
  title="正式对话与气泡";boundary="点击继续后，从等待节点的 next 口往下执行。实机气泡跟随角色。";
  Node t=card(0,10,Node.at("第8刻",8));
  Node line=action(1,10,"正式对话",Op.FORMAL,"看窗外");
  Node wait=action(2,10,"等待继续",Op.WAIT,null);
  Node bubble=action(3,10,"头顶气泡",Op.BUBBLE,"下雪了");
  Node actor=card(2,108,Node.constant("角色序号 0",Value.number(0)));
  flow(t,line,"触发正式对话，文字已预填。");
  flow(line,wait,"让对话停在这一刻，等观众确认。");
  flow(wait,bubble,"继续后显示头顶气泡。");
  wire(actor,"value",bubble,"actor","把角色序号接入 actor，首位角色是 0。");
  trials.add(new Trial("运行对话，点继续查看角色 0 的气泡。",8,Map.of(),List.of(line.id(),wait.id()),wait.id(),bubble.id()));
 }
 private void answers(){
  title="四类回答与事件";boundary="预填文字；课堂注入 pass=真。脚本 ID 用于匹配事件节点。";
  Node t=card(0,6,Node.at("第6刻",6));
  Node pass=card(0,62,Node.context("通行 pass","pass",Type.BOOLEAN));
  Node id=card(0,112,Node.constant("ID：gate",Value.object("gate")));
  Node plain=action(1,0,"普通回答",Op.ANSWER,"问路");
  Node cond=action(1,43,"条件回答",Op.CONDITIONAL_ANSWER,"通行");
  Node script=action(2,6,"脚本回答",Op.SCRIPT_ANSWER,"开门");
  Node end=action(1,100,"结束回答",Op.END_ANSWER,"告别");
  Node event=card(2,110,new Node("事件 gate",Op.EVENT,null,null,"gate",-1,Map.of()));
  Node line=action(3,110,"门内字幕",Op.SUBTITLE,"请进");
  flow(t,plain,"同一执行口可接多个回答。先接普通回答。");
  flow(t,cond,"再加一个带显示条件的回答。");
  wire(pass,"value",cond,"condition","pass 为真才显示通行选项。");
  flow(t,script,"脚本回答在选中时触发同 ID 的事件。");
  wire(id,"value",script,"scriptId","把对象 ID gate 接到脚本回答，匹配事件 gate。");
  flow(event,line,"事件被匹配后，发出门内字幕。");
  flow(t,end,"结束回答终止当前对话，没有 next 口。");
  var ctx=Map.of("pass",Value.bool(true));
  var options=List.of(plain.id(),cond.id(),script.id(),end.id());
  trials.add(new Trial("运行并选「开门」，核对事件 gate。",6,ctx,options,script.id(),line.id()));
  trials.add(new Trial("再次运行并选「告别」，检查对话结束。",6,ctx,options,end.id(),null));
 }
 private void endings(){
  title="守卫与双结局";boundary="课堂注入 key；实机默认上下文为空。结局仅在练习区预览。";
  Node t=card(0,4,Node.at("第12刻",12));
  Node key=card(0,108,Node.context("钥匙 key","key",Type.BOOLEAN));
  Node branch=card(1,58,new Node("守卫分支",Op.BRANCH));
  Node open=action(2,6,"结局一",Op.FORMAL,"抵达雪谷");
  Node stay=action(2,100,"结局二",Op.FORMAL,"留守城门");
  Node end=action(3,52,"结束回答",Op.END_ANSWER,"落幕");
  flow(t,branch,"到达城门，执行一次守卫判断。");
  wire(key,"value",branch,"condition","用是否持有钥匙作为守卫条件。");
  wire(branch,"yes",open,"in","有钥匙，进入雪谷。");
  wire(branch,"no",stay,"in","没有钥匙，留守城门。");
  flow(open,end,"第一条路径接到结束回答。");
  flow(stay,end,"第二条路径共用同一个结束回答。");
  for(boolean has:new boolean[]{false,true})trials.add(new Trial(has?"带钥匙运行，看到「抵达雪谷」后点「落幕」。":"空手运行，看到「留守城门」后点「落幕」。",12,
    Map.of("key",Value.bool(has)),List.of(has?open.id():stay.id(),end.id()),end.id(),null));
 }
 private void event(){
  title="时间触发与事件联动";boundary="回答触发同 ID 事件，核对字幕输出。课堂不播放场景特效。";
  Node t=card(0,4,Node.at("第40刻",40));
  Node cue=action(1,8,"提示字幕",Op.SUBTITLE,"钟声将至");
  Node script=action(2,8,"脚本回答",Op.SCRIPT_ANSWER,"敲钟");
  Node id=card(1,110,Node.constant("ID：bell",Value.object("bell")));
  Node event=card(2,110,new Node("事件 bell",Op.EVENT,null,null,"bell",-1,Map.of()));
  Node line=action(3,110,"结果字幕",Op.SUBTITLE,"钟楼亮起");
  flow(t,cue,"第40刻触发字幕效果。");
  flow(cue,script,"提示出现后，等待观众选择敲钟。");
  wire(id,"value",script,"scriptId","把 bell 接入脚本 ID，对应下方事件 bell。");
  flow(event,line,"事件收到同名 ID 后触发结果字幕。");
  trials.add(new Trial("从第0刻运行，选「敲钟」验证 bell 联动。",40,Map.of(),List.of(cue.id(),script.id()),script.id(),line.id()));
 }
}
