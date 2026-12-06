const fs=require('fs'); const P=require(process.argv[2]); const name=process.argv[3];
const b=fs.readFileSync(name+'.raw'); const w=b.readUInt32LE(0),h=b.readUInt32LE(4);
const img={w,h,data:new Uint8ClampedArray(b.buffer,b.byteOffset+8,w*h*4)};
const small=P.fitRGBA(img,520); const d=P._debug(small);
console.log('lines',d.lines.map(l=>[Math.round(l.theta*180/Math.PI),l.rho,Math.round(l.votes)]));
console.log('top',d.cands.sort((a,b)=>b.score-a.score).slice(0,5).map(c=>[c.score.toFixed(3),c.quad.map(p=>[Math.round(p.x*w/small.w),Math.round(p.y*h/small.h)]).join(' ')]));
