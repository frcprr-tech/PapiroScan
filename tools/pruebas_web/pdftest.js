const fs=require('fs'); const W=require(process.argv[2]);
const jp=['foto0.jpg','foto1.jpg'].map(f=>new Uint8Array(fs.readFileSync(f)));
fs.writeFileSync('prueba.pdf', W.build(jp,'Factura de enero ñandú'));
console.log(W.jpegSize(jp[0]));
