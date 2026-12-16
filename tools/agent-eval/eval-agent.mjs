import fs from 'node:fs';
const G='http://127.0.0.1:8100';
const kb=JSON.parse(fs.readFileSync('agent-gateway/data/kb.json','utf8'));
const arts=(kb.articles||kb).filter(a=>a.status==='PUBLISHED');
const byCat={};for(const a of arts){(byCat[a.category||'其他'] ||= []).push(a);}
const pick=[];for(const c of Object.keys(byCat)) pick.push(...byCat[c].slice(0,Math.max(2,Math.ceil(30/Object.keys(byCat).length))));
const sample=pick.slice(0,30);
async function ask(q){
  const t0=Date.now();
  const r=await fetch(G+'/api/v1/agent/consult/ask',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({question:q})});
  const j=await r.json();const d=j.data||{};
  return {ms:Date.now()-t0,noAnswer:!!d.no_answer,cites:(d.citations||[]).map(c=>c.article_no||c.article_id),engine:d.engine,conf:d.confidence};
}
const rows=[];const lat=[];
for(const a of sample){
  const q=(a.title||'').replace(/[？?。.]$/,'');
  const res=await ask(q);
  lat.push(res.ms);
  const top1=res.cites[0]===a.article_no;
  const hit3=res.cites.includes(a.article_no);
  rows.push({q,exp:a.article_no,got:res.cites.slice(0,3).join(','),top1,hit3,na:res.noAnswer,ms:res.ms,engine:res.engine});
}
const off=['火星殖民政策怎么申请','如何考取民航飞行执照','股票账户怎么开','量子力学的叠加态是什么','公司年报怎么看','怎么申请出国留学'];
const offRows=[];for(const q of off){const r=await ask(q);offRows.push({q,noAnswer:r.noAnswer,cites:r.cites.length,ms:r.ms});}
const terms=['灭火器过期','灭火器压力不足','燃气泄漏','电线裸露','配电箱破损','电动车入户充电','消防通道被纸箱占用','安全出口堵塞','消火栓被遮挡','楼道堆放杂物','应急灯不亮','墙体开裂','外墙脱落','井盖缺失','监控损坏'];
const sug=[];for(const t of terms){
  const r=await fetch(G+'/api/v1/agent/patrol/suggest',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({description:'日常巡查发现'+t+'，需要处理'})});
  const j=await r.json();const d=j.data||{};
  sug.push({term:t,type:d.hazard_type,level:d.hazard_level,hits:(d.rule_hits||[]).map(h=>h.term).join('+')});
}
const pct=(a,p)=>{const s=[...a].sort((x,y)=>x-y);return s[Math.min(s.length-1,Math.floor(s.length*p))];};
const sum={n:sample.length,top1:rows.filter(r=>r.top1).length,hit3:rows.filter(r=>r.hit3).length,off:off.length,offNR:offRows.filter(r=>r.noAnswer).length,offQuiet:offRows.filter(r=>r.cites===0).length,engines:{},p50:pct(lat,0.5),p95:pct(lat,0.95),sug:sug.length,sugTyped:sug.filter(s=>!!s.type).length};
for(const r of rows) sum.engines[r.engine||'none']=(sum.engines[r.engine||'none']||0)+1;
fs.writeFileSync('.tools/eval-report.json',JSON.stringify({sum,rows,offRows,sug},null,1),'utf8');
console.log(JSON.stringify(sum));
console.log('MISS:',rows.filter(r=>!r.hit3).map(r=>r.q+' -> '+r.got).join(' | ')||'none');
console.log('OFF:',offRows.map(r=>r.q+'='+(r.noAnswer?'NA':'ANSWER')+',cites='+r.cites).join(' | '));
console.log('SUG:',sug.map(s=>s.term+':'+s.type+'/'+s.level).join(' | '));
