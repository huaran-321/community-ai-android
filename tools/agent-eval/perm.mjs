import fs from 'node:fs';
const BASE='http://127.0.0.1:8000';
async function login(u,p,d){const r=await fetch(BASE+'/api/v1/auth/login',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({username:u,password:p,device:d})});const j=await r.json();return j.code===0?j.data.access_token:'';}
const spec=await (await fetch(BASE+'/openapi.json')).json();
const gets=Object.entries(spec.paths).filter(([p,ops])=>ops.get&&!p.includes('{')&&p.startsWith('/api/')).map(([p])=>p).sort();
const accts=[['superadmin','Admin@12345','pc'],['manager','Manager@12345','pc'],['account','Account@12345','android'],['collector2','Collector2@12345','android'],['record','Record@12345','android'],['resident','Resident@12345','android'],['tenant','Tenant@12345','android'],['patrol','Patrol@12345','android'],['teammate','Teammate@2026','android']];
const toks={};for(const [u,p,d] of accts) toks[u]=await login(u,p,d);
const rows=[];const head=['endpoint',...accts.map(a=>a[0])];rows.push(head.join('\t'));
for(const p of gets){
  const row=[p];
  for(const [u] of accts){
    try{const r=await fetch(BASE+p,{headers:{authorization:'Bearer '+toks[u]}});row.push(r.status===200?'200':(r.status===403?'403':String(r.status)));}
    catch(e){row.push('ERR');}
  }
  rows.push(row.join('\t'));
}
fs.writeFileSync('.tools/perm-matrix.tsv',rows.join('\n'),'utf8');
console.log('endpoints',gets.length,'accounts',accts.length);
console.log(rows.slice(0,8).join('\n'));
