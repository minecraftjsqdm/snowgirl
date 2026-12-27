package com.thedims.snowgirl.creator;

import com.google.gson.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class AgentClient {
 static final Gson G=new Gson();
 static final String[] TYPES={"OpenAI 兼容","Anthropic","本机兼容"};
 static final String[] BASE={"https://api.openai.com/v1","https://api.anthropic.com/v1","http://127.0.0.1:11434/v1"};
 record Model(int type,String url,String model,String cipher){
  URI endpoint(){
   if(type<0||type>=3||url.length()>512||!model.matches("[A-Za-z0-9._:/@+-]{1,128}"))throw new IllegalArgumentException();
   URI u=URI.create(url);boolean local=Set.of("127.0.0.1","localhost","[::1]").contains(u.getHost());
   if(u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||type==2&&!local||!("https".equals(u.getScheme())||local&&"http".equals(u.getScheme())))throw new IllegalArgumentException();
   String suffix=type==1?"/messages":"/chat/completions";
   String base=url.replaceFirst("/+$","");if(u.getPath().isEmpty()||u.getPath().equals("/"))base+="/v1";
   return URI.create(base.endsWith(suffix)?base:base+suffix);
  }
  Model secure(String key)throws Exception{
   endpoint();if(key.isEmpty())return this;
   if(!key.matches("[!-~]{1,512}"))throw new IllegalArgumentException();
   return new Model(type,url,model,dpapi(true,key,endpoint().toString()));
  }
 }
 record Profiles(List<Model> models,int selected){
  static Profiles read(Path file)throws IOException{
   if(!Files.exists(file))return new Profiles(List.of(),-1);
   if(Files.size(file)>262144)throw new IOException();
   Profiles p=G.fromJson(Files.readString(file),Profiles.class);
   if(p.models.size()>24||p.selected< -1||p.selected>=p.models.size())throw new IOException();
   for(Model m:p.models){m.endpoint();if(m.cipher.length()>8192)throw new IOException();}return p;
  }
  void save(Path file)throws IOException{
   Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),"agent-",".tmp");
   try{Files.writeString(tmp,G.toJson(this));Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
  }
 }
 // Fixed script only. Both stdin lines and stdout use ASCII base64; no key in argv or environment.
 private static String dpapi(boolean protect,String input,String endpoint)throws Exception{
  if(!System.getProperty("os.name").startsWith("Windows"))throw new IOException();
  String script="$ErrorActionPreference='Stop';Add-Type -AssemblyName System.Security;"
    +"$e=[Convert]::FromBase64String([Console]::ReadLine());$b=[Convert]::FromBase64String([Console]::ReadLine());"
    +"$r=[Security.Cryptography.ProtectedData]::"+(protect?"Protect":"Unprotect")+"($b,$e,[Security.Cryptography.DataProtectionScope]::CurrentUser);[Console]::Write([Convert]::ToBase64String($r))";
  String exe=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe").toString();
  Process p=new ProcessBuilder(exe,"-NoProfile","-NonInteractive","-Command",script).redirectError(ProcessBuilder.Redirect.DISCARD).start();
  try{
   var enc=Base64.getEncoder();String data=protect?enc.encodeToString(input.getBytes(UTF_8)):input;
   if(data.length()>8192||!data.matches("[A-Za-z0-9+/=]+"))throw new IOException();
   try(var out=p.getOutputStream()){out.write((enc.encodeToString(endpoint.getBytes(UTF_8))+"\n"+data+"\n").getBytes(UTF_8));}
   if(!p.waitFor(8,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException();
   try(var in=p.getInputStream()){String value=new String(in.readNBytes(8193),UTF_8);if(value.isBlank()||value.length()>8192)throw new IOException();return protect?value:new String(Base64.getDecoder().decode(value),UTF_8);}
  }finally{p.destroyForcibly();}
 }
 record Turn(String role,String content){}
 static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
 static String send(Model m,String system,List<Turn> history,String prompt,byte[] png)throws Exception{
  URI uri=m.endpoint();boolean claude=m.type==1;
  var req=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(45)).header("Content-Type","application/json");
  if(claude)req.header("anthropic-version","2023-06-01");
  if(!m.cipher.isEmpty()){
   String key=dpapi(false,m.cipher,uri.toString());
   if(claude)req.header("x-api-key",key);else req.header("Authorization","Bearer "+key);
  }
  JsonObject body=new JsonObject();body.addProperty("model",m.model);body.addProperty("max_tokens",3072);body.addProperty("stream",false);
  JsonArray messages=new JsonArray();body.add("messages",messages);
  if(claude)body.addProperty("system",system);else messages.add(G.toJsonTree(new Turn("system",system)));
  for(Turn turn:history)messages.add(G.toJsonTree(turn));
  JsonObject last=G.toJsonTree(new Turn("user",prompt)).getAsJsonObject();messages.add(last);
  if(png!=null){
   if(png.length>1048576)throw new IOException();String data=Base64.getEncoder().encodeToString(png);
   Object image=claude?Map.of("type","image","source",Map.of("type","base64","media_type","image/png","data",data)):
     Map.of("type","image_url","image_url",Map.of("url","data:image/png;base64,"+data));
   last.add("content",G.toJsonTree(List.of(Map.of("type","text","text",prompt),image)));
  }
  byte[] bytes=G.toJson(body).getBytes(UTF_8);if(bytes.length>1600000)throw new IOException();
  var future=HTTP.sendAsync(req.POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(),HttpResponse.BodyHandlers.ofInputStream());
  HttpResponse<InputStream> response;
  try{response=future.get(46,TimeUnit.SECONDS);}finally{future.cancel(true);}
  try(InputStream in=response.body()){
   if(response.statusCode()!=200)returnError(response.statusCode());
   var read=CompletableFuture.supplyAsync(()->{try{return in.readNBytes(262145);}catch(IOException e){throw new CompletionException(e);}});
   byte[] raw=read.get(20,TimeUnit.SECONDS);if(raw.length>262144)throw new IOException();
   var json=JsonParser.parseString(new String(raw,UTF_8)).getAsJsonObject();String text;
   if(claude){StringBuilder b=new StringBuilder();for(var part:json.getAsJsonArray("content")){var o=part.getAsJsonObject();if("text".equals(o.get("type").getAsString()))b.append(o.get("text").getAsString());}text=b.toString();}
   else text=json.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content").getAsString();
   if(text.isBlank()||text.length()>24000)throw new IOException();return text.strip();
  }
 }
 static final class Status extends IOException{Status(int n){super("HTTP "+n);}}
 private static void returnError(int code)throws Status{throw new Status(code);}
}
