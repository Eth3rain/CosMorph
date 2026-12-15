import * as T from 'three';
import {GLTFLoader} from 'three/examples/jsm/loaders/GLTFLoader.js';
import {OrbitControls} from 'three/examples/jsm/controls/OrbitControls.js';
const canvas=document.querySelector('canvas'),r=new T.WebGLRenderer({canvas,alpha:true,antialias:true,preserveDrawingBuffer:true});
const scene=new T.Scene(),camera=new T.PerspectiveCamera(27,1,.01,50),c=new OrbitControls(camera,canvas);
c.enableDamping=false;c.minDistance=.25;c.maxDistance=8;
const sun=(x,y,z,i,col)=>{const l=new T.DirectionalLight(col,i);l.position.set(x,y,z);scene.add(l)};
scene.add(new T.HemisphereLight(0xfffafa,0xf6e1d9,1.42));sun(-3,4,5,1.55,0xfffafa);sun(3,1,3,.68,0xdceaff);sun(1,3,-4,1.35,0xfff1df);
const floor=document.createElement('canvas');floor.width=floor.height=256;
const ctx=floor.getContext('2d'),grad=ctx.createRadialGradient(128,128,0,128,128,126);grad.addColorStop(0,'#3e2b2680');grad.addColorStop(1,'#39241c00');ctx.fillStyle=grad;ctx.fillRect(0,0,256,256);
const shadow=new T.Mesh(new T.PlaneGeometry(1.2,.66),new T.MeshBasicMaterial({map:new T.CanvasTexture(floor),transparent:true,depthWrite:false}));shadow.rotation.x=-Math.PI/2;shadow.position.y=-.001;scene.add(shadow)
const render=()=>r.render(scene,camera);
let mode=0,angle=0,avatar,height;
function frame(){
 const a=angle*Math.PI/180, h=height;
 const d=h*[2.56,1.14,.396,1.52][mode]*Math.max(1,[.66,.73,.72,.62][mode]/camera.aspect);
 c.target.set(0,h*[.5,.742,.921,.305][mode],mode===2?.065:0);
 camera.position.copy(c.target).add(new T.Vector3(d*Math.sin(a),[.12,.027,0,.03][mode],d*Math.cos(a)));
 c.update();render();
 document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('on',+b.dataset.mode===mode||+b.dataset.angle===angle))
}
function size(){r.setPixelRatio(Math.min(2,Math.max(1.5,devicePixelRatio)));r.setSize(canvas.clientWidth,canvas.clientHeight,false);camera.aspect=canvas.clientWidth/canvas.clientHeight;camera.updateProjectionMatrix();if(avatar)frame()}
addEventListener('resize',size);size();c.addEventListener('change',render);
document.querySelectorAll('nav button').forEach(b=>b.onclick=()=>{if(!avatar)return;if('mode'in b.dataset)mode=+b.dataset.mode;else angle=+b.dataset.angle;frame()});
const loader=new GLTFLoader();

window.show=async function(raw,head,scale){
 const [base,face]=await Promise.all([raw,head].map(async s=>(await loader.parseAsync(s,"")).scene));if(avatar){scene.remove(avatar);avatar.traverse(o=>{if(o.isMesh){o.geometry.dispose();for(const m of [].concat(o.material)){m.map?.dispose();m.dispose()}}})}
 avatar=new T.Group()
 face.scale.setScalar(scale);avatar.add(base,face);scene.add(avatar)
 if(height!==scale*1.67){height=scale*1.67;frame()}else render();window.done=true
}

const form=document.querySelector('form'), info=document.querySelector('#info'), status=document.querySelector('#status');
const fields=[['身高',167,130,210],['胸围',84,45,150],['腰围',65,45,150],['臀围',93,45,150],['肩宽',37,25,65],['松量',7,0,40],['成衣胸围','',48,220],['中腰','',48,220],['成衣肩宽','',24,72],['袖口','',12,78],['衣长',60,20,170],['袖长',56,0,85],['领围',37,22,90],['下摆','',30,260]];
const inputs=fields.map(([name,value,min,max],i)=>{
 const label=document.createElement('label');
 label.innerHTML=name+'<input type=number step=any min="'+min+'" max="'+max+'" value="'+value+'" '+(value!==''?'required':'')+'>';
 document.querySelector(i<5?'#bodyFields':'#shirtFields').append(label);
 return label.lastChild;
});
function resolve(){
 const v=inputs.map(el=>el.value===''?null:+el.value);
 const fill=(i,n)=>{inputs[i].placeholder=+n.toFixed(1);if(v[i]===null)v[i]=+n.toFixed(1)};
 fill(6,v[1]+v[5]);fill(7,v[2]+v[5]+(form.look.value==='BEIGE'?13:3));fill(8,v[4]+1.2);fill(9,v[11]<=32?v[1]*.31+4+v[5]*.5:23);
 fill(13,form.look.value==='TUX'?155:form.look.value==='GALA'?210:Math.max(v[3],v[1])+v[5]+4);
 return v;
}

const $=x=>document.getElementById(x)
const sportData=fetch("/sport.glb").then(r=>r.arrayBuffer())
const head=fetch('/head.glb').then(r=>r.arrayBuffer())
form.cloth.innerHTML=form.fabric.innerHTML=Object.entries({COTTON:'纯棉',BLEND:'混纺',DENIM:'牛仔',SILK:'真丝',LINEN:'亚麻',WOOL:'羊毛',POLYESTER:'涤纶'}).map(([v,t])=>'<option value="'+v+'">'+t+'</option>').join('')
form.cloth.options[1].defaultSelected=true
const controls=[...form.querySelectorAll('input:not(#cmd),select')]
let current,stack=[],ticket=0
function labels(){
 const dress=['TUX','GALA'].includes(form.look.value),skirt=form.kind.selectedIndex<3
 $('bottoms').disabled=dress;$('bottoms').style.display=dress?'none':'grid'
 $('lowerTitle').textContent=dress?'连身款 · 已保留下装搭配':'独立下装'
 $('lengthTitle').textContent=skirt?'裙长':'裤长';$('widthTitle').textContent=skirt?'裙摆围':'单腿裤脚围'
 form.widthCm.min=skirt?100:30;form.widthCm.max=skirt?260:87
 resolve()
}
form.kind.onchange=()=>{
 const i=form.kind.selectedIndex;if(i===6){form.shade.value="#343238";form.extra.value=2;form.cloth.value="BLEND"}
 form.drop.value=[52,58,85,93,94,41,90][i];form.widthCm.value=[138,175,210,43,65,57,30][i];labels();update()
}
function setTop(){
 const i=form.look.selectedIndex
 ;[5,10,11,12].forEach((j,k)=>inputs[j].value=[[7,60,56,37],[10,59,21,37],[12,69,58,37],[5,137,0,37],[7,106,54,37],[5,32,16,37],[13,71,55,37]][i][k])
 for(const j of [6,7,8,9,13])inputs[j].value=''
 form.collar.selectedIndex=[0,1,3,3,3,3,0][i];form.fabric.value=['COTTON','COTTON','WOOL','SILK','WOOL','BLEND','WOOL'][i]
 form.tint.value=['#e7e3f8','#91b8b5','#334361','#943959','#24232e','#315989','#e6ddcb'][i];labels()
}
form.look.onchange=()=>{setTop();update()}
function preset(n){
 if(n==='beige'){
  form.look.value='BEIGE';setTop();form.kind.value='A_LINE';form.cloth.value='WOOL'
  form.drop.value=45;form.extra.value=3;form.widthCm.value=116;form.shade.value='#e6ddcb';update();return
 }
 form.look.value=n==='sport'?'SPORT':n==='urban'?'SUIT':'TUX';setTop()
 if(n==='sport'||n==='urban'){
  const sport=n==='sport'
  form.kind.value=sport?'LEGGINGS':'WIDE'
  form.drop.value=sport?90:91;form.widthCm.value=sport?30:59
  form.extra.value=sport?2:5;form.shade.value=sport?'#343238':'#35333b'
  form.cloth.value=sport?'BLEND':'WOOL'
  if(!sport){inputs[10].value=53;inputs[11].value=52;inputs[5].value=9;form.tint.value='#ddd4c5'}
 }
 update()
}
for(const n of ['beige','sport','urban','tux'])$(n).onclick=()=>preset(n)
async function update(back=false){
 labels();if(!form.reportValidity())return
 const id=++ticket,v=resolve(),values=controls.map(x=>x.value);$('play').disabled=true
 status.textContent='正在重新拟合…'
 try{
 const res=await fetch('/fit',{method:'POST',body:args(v).join(',')})
 if(!res.ok)throw Error('fit')
 const packed=await res.arrayBuffer(),len=new DataView(packed).getUint32(8,true),raw=packed.slice(0,len),face=await head;if(ticket!==id)return
 await window.show(raw,face,v[0]/167)
 const sportTop=form.look.value==='SPORT',sportPants=form.kind.value==='LEGGINGS'&&!$('bottoms').disabled
 const sportMesh=await styleOutfit(v,sportTop,sportPants)
 render()
 const count=+res.headers.get('X-Frames'),frames=new Float32Array(packed,len),span=frames.length/count/2
 const patches=[]
 avatar.children[0].traverse(o=>{if(o.isMesh&&o.material.name==='Garment'&&patches.length<2)patches.push(o.geometry)})
 const originals=patches.map(g=>g.attributes.position.array.slice(0,span))
 const play=$('play')
 play.disabled=false
 play.onclick=()=>{
  play.disabled=true
  const start=performance.now()
  function tick(now){
    if(ticket!==id){play.disabled=false;return}
    const t=Math.min(count-1,Math.floor((now-start)/72))
    patches.forEach((g,j)=>{
      const pos=g.attributes.position
      for(let i=0;i<span;i++)pos.array[i]=originals[j][i]+(frames[(t*2+j)*span+i]-frames[((count-1)*2+j)*span+i])
      pos.needsUpdate=true;g.computeVertexNormals()
    })
    if(sportMesh)sportMesh(t,frames,span,count)
    render()
    if(t<count-1)requestAnimationFrame(tick);else play.disabled=false
  }
  requestAnimationFrame(tick)
 }
 if(back)stack.pop();else if(current&&String(values)!==String(current)){stack.push(current);if(stack.length>20)stack.shift()}
 current=values;$('undo').disabled=!stack.length
 const m=JSON.parse(res.headers.get('X-Fit'))
 info.textContent='模型胸 / 腰 / 臀截面　'+m.map(x=>x.toFixed(1)).join(' / ')+' cm'+(form.drop.value>v[0]*.549&&!['TUX','GALA'].includes(form.look.value)?' · 下装已限至脚踝':'')
 status.textContent=m.some((x,i)=>Math.abs(x-v[i+1])>.5)?'围度超出拟合范围':'已应用';window.applied=id
 }catch(e){console.error(e);status.textContent='生成失败，请检查输入'}
}
$('undo').onclick=()=>{if(stack.length){controls.forEach((x,i)=>x.value=stack.at(-1)[i]);update(true)}}
$('cn').onclick=()=>{[160,84,66,90,38].forEach((v,i)=>inputs[i].value=v);update()}
form.oninput=e=>{if(e.target.id==='cmd')return;resolve();status.textContent='待应用'}
form.onsubmit=e=>{e.preventDefault();update()}
form.onreset=()=>setTimeout(()=>preset('beige'),0)
preset('beige')

function args(v){return [...v,form.collar.value,form.tint.value.slice(1),form.fabric.value,form.look.value==='SPORT'?'TEE':form.look.value,form.kind.value==='LEGGINGS'?'STRAIGHT':form.kind.value,form.drop.value,form.extra.value,form.widthCm.value,form.shade.value.slice(1),form.cloth.value]}

$('send').onclick=async()=>{
 const txt=$('cmd').value.trim()
 if(txt==='撤销'||txt==='撤销修改'){$('undo').click();return}
 if(!txt||!form.reportValidity())return
 if(['A款','换成A款','米色西装','米色西装短裙','换成米色西装短裙','A款米色西装短裙'].includes(txt)){$('cmd').value='';preset('beige');return}
 if(['运动套装','蓝调运动','运动服','换成运动套装'].includes(txt)){preset('sport');return}
 if(txt.includes('短西装')){preset('urban');return}
 if(txt.includes('运动裤')){form.kind.value='LEGGINGS';form.kind.onchange();return}
 if(txt.includes('运动衫')){form.look.value='SPORT';form.look.onchange();return}
 try{
 const res=await fetch('/command',{method:'POST',body:[...args(resolve()),txt].join(',')})
 if(!res.ok)throw Error()
 let [look,length,sleeve,ease,tint,fabric,kind,drop,extra,width,shade,cloth]=(await res.text()).split(',')
 if(form.look.value==='SPORT'&&look==='TEE'&&!/[TtＴ]恤/.test(txt))look='SPORT'
 if(form.kind.value==='LEGGINGS'&&kind==='STRAIGHT'&&!txt.includes('直筒裤'))kind='LEGGINGS'
 if(look!==form.look.value){
  for(const i of [6,7,8,9,13])inputs[i].value=''
  inputs[12].value=37;form.collar.value=({SHIRT:'TURNDOWN',TEE:'ROUND',SUIT:'VNECK',GALA:'VNECK',TUX:'VNECK',SPORT:'VNECK',BEIGE:'TURNDOWN'})[look]
 }
 if(+ease!==+inputs[5].value){inputs[6].value='';inputs[7].value=''}
 inputs[10].value=length;inputs[11].value=sleeve;inputs[5].value=ease
 for(const [k,v] of Object.entries({look,tint,fabric,kind,drop,extra,widthCm:width,shade,cloth}))form[k].value=v
 $('cmd').value='';await update()
 }catch{status.textContent='请核对款式或尺寸'}
}
$('cmd').onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();$('send').click()}}

// AB07 is split along the gap between the two original garment islands.
async function styleOutfit(v,top,pants){
 const s=v[0]/167,base=avatar.children[0],kit=(await loader.parseAsync(await sportData,'')).scene
 const [skin,shoes,shirt,head07]=kit.children.slice()
 const smooth=T.MathUtils.smoothstep
 function keep(o,predicate){
  const geo=o.geometry,p=geo.attributes.position,ii=geo.index.array,out=[]
  for(let i=0;i<ii.length;i+=3){
   const a=ii[i],b=ii[i+1],c=ii[i+2]
   if(predicate((p.getY(a)+p.getY(b)+p.getY(c))/3,Math.abs((p.getX(a)+p.getX(b)+p.getX(c))/3)))out.push(a,b,c)
  }
  geo.setIndex(out)
 }
 const leg=shirt.clone();leg.geometry=shirt.geometry.clone();leg.material=shirt.material.clone()
 const h=+form.drop.value
 const shorten=Math.max(0,.9-h/100/s)
 for(const o of base.children){
  const n=o.material.name
  if(n==='Fitted body'){
   if(pants&&!top){
    const p=o.geometry.attributes.position
    for(let j=0;j<p.count;j++){
     const y=p.getY(j)/s,x=p.getX(j)/s
     if(Math.abs(x)<.18&&y<1.045&&y>.90){
      const w=1-.18*(1-smooth(y,.952,1.045))
      p.setXYZ(j,p.getX(j)*w,p.getY(j),p.getZ(j)*w)
     }
    }
    p.needsUpdate=true
   }
   if(top&&pants&&shorten<.01)o.visible=false
   else keep(o,(y,x)=>{
    y/=s;x/=s
    if(y<.098)return false
    const arm=x>.181&&y>.68
    if(top&&(arm||y>1.002))return false
    if(pants&&!arm&&y<.938&&y>.108+shorten)return false
    if(!top&&y>1.24&&y<1.386&&x>.077&&x<.174&&v[11]>0)return false
    if(!top&&!pants&&n==='Fitted body'&&y<.099)return false
    return true
   })
  }else if(n==='Trousers'||n==='Companion skirt')o.visible=!pants
  else if(top)o.visible=false
 }
 const add=o=>{o.scale.setScalar(s);avatar.add(o)}
 add(shoes)
 const chest=v[1]/84/s,waist=v[2]/65/s,hip=v[3]/93/s,shoulder=v[4]/37/s
 const loosen=(v[5]-5)/100,wide=(+form.extra.value-2)/100
 function deform(o,part){
  let p=o.geometry.attributes.position
  for(let i=0;i<p.count;i++){
   let x=p.getX(i),y=p.getY(i),z=p.getZ(i),ax=Math.abs(x),sign=Math.sign(x)
   const arm=part!=='leg'?smooth(ax,.135,.175)*smooth(y,.683,.79):0
   const rib=smooth(y,1.072,1.216),neck=smooth(y,1.23,1.408),middle=smooth(y,.87,1.074)
   const ratio=(hip-1)*(1-middle)+(waist-1)*middle*(1-rib)+(chest-1)*rib*(1-neck)
   const sideMove=arm*((shoulder-1)*.16+Math.max(0,hip-1)*.17*(1-neck)+(!pants?.024:0)*(1-smooth(y,.90,1.24)))
   const delta=ratio*(1-arm)+neck*(shoulder-1)*.68*(1-arm)
   x+=x*delta+sign*sideMove
   z+=(z-.03)*ratio*(1-arm)
   if(part==='skin'&&!pants){
    const t=(1-smooth(y,1.012,1.124))*(1-arm)
    z-=.042*t;x*=1-.065*t
   }
   if(part==='leg'&&!top){
    const t=smooth(y,.59,.87)
    z-=.036*t
    const tuck=smooth(y,Math.max(.5,1.406-v[10]*.01/s)-.02,Math.max(.5,1.406-v[10]*.01/s)+.04)
    z*=1-.14*tuck;x*=1-.10*tuck
   }
   if(part==='shirt'){
    const end=1-smooth(y,1.155,1.345),open=smooth(y,1.31,1.39)*(1-smooth(ax,.04,.105))
    const fit=loosen+(v[6]-v[1]-v[5])/100+(v[7]-v[2]-v[5]-3)/130*end
    const hem=(v[13]-Math.max(v[3],v[1])-v[5]-4)/140
    const ease=Math.max(-.025,fit+hem*end)
    x+=x*(1-arm)*ease+sign*(v[8]-v[4]-1.2)*.004*arm+(x-sign*.19)*arm*(v[9]-(v[1]*.31+4+v[5]*.5))*.02
    x+=x*open*(v[12]-37)*.017
    z+=(z-.025)*ease
    y-=end*((1-arm)*(v[10]/s-32)+arm*(v[11]/s-16))*.01
    if(form.collar.value==='ROUND'&&z>.045)y+=open*.022
    if(form.collar.value==='STAND')y+=open*.035
   }else if(part==='leg'){
    const tip=1-smooth(y,.09,.46)
    const dx=x-sign*.085
    x+=dx*(wide+tip*(+form.widthCm.value-30)/39)
    z+=(z-.025)*(wide+tip*(+form.widthCm.value-30)/39)
    y+=Math.max(-.016,.9-h/100/s)*(1-smooth(y,.085,.85))
   }
   p.setXYZ(i,x,y,z)
  }
  p.needsUpdate=true;o.geometry.computeVertexNormals()
 }
 if(top){
  if(!pants)keep(skin,(y,x)=>y>1.007||x>.18)
  deform(skin,'skin');add(skin)
  keep(shirt,y=>y>1.045);deform(shirt,'shirt');add(shirt)
 }
 function shade(mesh,hex,reference,fabric){
  const mat=mesh.material
  if(hex!==reference){
   const tint=new T.Color(hex)
   mat.onBeforeCompile=shader=>{
    shader.uniforms.tint={value:tint}
    shader.fragmentShader='uniform vec3 tint;'+shader.fragmentShader.replace('#include <map_fragment>', '#include <map_fragment>\n float k=dot(diffuseColor.rgb,vec3(.3,.5,.2));diffuseColor.rgb=mix(tint*(.7+2.*k), diffuseColor.rgb, smoothstep(.44,.72,k));')
   }
  }
  mat.roughness=fabric==='SILK'?.46:fabric==='POLYESTER'?.68:.88
 }
 if(pants){keep(leg,y=>y<1.045);deform(leg,'leg');add(leg);shade(leg,form.shade.value,'#343238',form.cloth.value)}
 if(!top)return
 shade(shirt,form.tint.value,'#315989',form.fabric.value)
 // Transfer simulated front/back panel displacement to the original textured garment.
 const pos=shirt.geometry.attributes.position,orig=pos.array.slice()
 return (frame,frames,span,count)=>{
  for(let i=0;i<pos.count;i++){
   const x=orig[i*3],y=orig[i*3+1],z=orig[i*3+2],side=z>.035?0:1
   const col=Math.round(40+40*Math.asin(T.MathUtils.clamp(x/.17,-1,1))*2/Math.PI*(side?-1:1))
   const row=Math.round(38*smooth(y,1.105,1.24))
   const k=side*span+(row*81+col)*3,amt=(1-smooth(y,1.12,1.245))*(1-smooth(Math.abs(x),.12,.17))*.48/s
   for(let a=0;a<3;a++)pos.array[i*3+a]=orig[i*3+a]+amt*(frames[frame*span*2+k+a]-frames[(count-1)*span*2+k+a])
  }
  pos.needsUpdate=true;shirt.geometry.computeVertexNormals()
 }
}
