// Signaling: satu sesi = satu receiver + satu controller. Pasang di belakang TLS (wss).
const {WebSocketServer}=require('ws'),crypto=require('crypto');
const wss=new WebSocketServer({port:process.env.PORT||8080,maxPayload:65536}),rooms=new Map();
function ice(){
  const list=[{urls:'stun:stun.l.google.com:19302'}],{TURN_URL:u,TURN_SECRET:s}=process.env;
  if(u&&s){const name=String(Math.floor(Date.now()/1000)+14400);
    list.push({urls:u,username:name,credential:crypto.createHmac('sha1',s).update(name).digest('base64')});}
  return list;
}
const send=(w,o)=>w&&w.readyState===1&&w.send(JSON.stringify(o));
function end(token){
  const r=rooms.get(token);if(!r)return;
  rooms.delete(token);clearTimeout(r.timer);
  for(const w of [r.host,r.guest])if(w){send(w,{type:'end'});w.close();}
}
wss.on('connection',ws=>{
  let token,role;
  ws.alive=true;ws.on('pong',()=>ws.alive=true);ws.on('error',()=>{});
  ws.on('message',data=>{
    let m;try{m=JSON.parse(data);}catch{return;}
    if(!m)return;
    if(m.type==='create'&&!role){
      token=crypto.randomBytes(24).toString('base64url');role='host';
      rooms.set(token,{host:ws,timer:setTimeout(end,300000,token)});   // QR berlaku 5 menit
      send(ws,{type:'created',token,ice:ice()});
    }else if(m.type==='join'&&!role){
      const r=rooms.get(m.token);
      if(!r||r.guest){send(ws,{type:'end'});return ws.close();}
      token=m.token;role='guest';r.guest=ws;clearTimeout(r.timer);
      send(ws,{type:'joined',ice:ice()});send(r.host,{type:'request'});
    }else if(m.type==='signal'){
      const r=rooms.get(token);if(r)send(role==='host'?r.guest:r.host,m);
    }else if(m.type==='end')end(token);
  });
  ws.on('close',()=>token&&end(token));
});
setInterval(()=>wss.clients.forEach(w=>{if(!w.alive)return w.terminate();w.alive=false;w.ping();}),20000);
