// Run with Node.js 18+ from the project directory. No camera or files are written.
const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict')
let app,events=[],calls=[]
const context={
 Vue:{createApp:o=>({mount(){app=o}})},
 window:{addEventListener(){}},document:{addEventListener(){},documentElement:{style:{},scrollHeight:3000}},
 Device:{cameraWifi:()=>true,automatic:()=>true,saved:()=>'',action:(key,index)=>calls.push([key,index]),inspect:i=>events.push(i),fullscreen(){}},
 innerHeight:750,innerWidth:360,setInterval(){},setTimeout(){},clearTimeout(){},clearInterval(){}
}
vm.createContext(context)
for(const file of ['remote.js','photos.js','app.js'])vm.runInContext(fs.readFileSync('src/main/assets/'+file,'utf8'),context)
const mix=app.mixins[0],ui={...mix.data(),...app.data(),$nextTick:fn=>fn()}
for(const [k,v] of Object.entries({...mix.methods,...app.methods}))ui[k]=v.bind(ui)
for(const [k,v] of Object.entries(mix.computed))Object.defineProperty(ui,k,{get:v.bind(ui)})
app.mounted.call(ui)
const send=(key,...args)=>context.window.receive(key,args)
send('ready',4,'card')
for(let i=0;i<4;i++)send('item',i+10,'photo.jpg','',i<2?'2026-11-27':'2026-11-29')
send('page',4);send('done')
assert.equal(ui.days.length,2)
ui.tap(0);assert.equal(ui.current[0],10)
ui.showPhoto(1);send('detail',10,'stale');assert.equal(ui.detail,null)
send('detail',11,'large');assert.equal(ui.detail,'large')
assert.deepEqual(calls,[['page',0]])
ui.download();send('saved');send('done');ui.closePhoto()
ui.gesture={i:0,before:new Set(),remove:false}
ui.range(3);ui.range(2);ui.gesture=null
assert.equal(ui.selected.size,3)
ui.download();send('saved');send('done');send('note','failed');send('done');send('saved');send('done')
assert.deepEqual([...ui.selected],[1])
ui.download();send('saved');send('done')
assert.equal(ui.selected.size,0)
assert.deepEqual(calls.slice(1),[11,10,11,12,11].map(i=>['save',i]))
console.log('PASS: date groups, preview, no auto-save, single download, slide range, batch, failure retry')

const stage={
 getBoundingClientRect:()=>({width:360,height:750,left:0,top:0}),
 querySelector:()=>({naturalWidth:1200,naturalHeight:1800})
}
function gesture(method,positions,released=[]){
 const points=list=>list.map(([clientX,clientY])=>({clientX,clientY}))
 ui[method]({currentTarget:stage,touches:points(positions),changedTouches:points(released)})
}
ui.showPhoto(1)
gesture('swipeStart',[[100,350],[200,350]])
gesture('swipeMove',[[50,350],[250,350]])
assert.equal(ui.zoom,2);assert.equal(ui.dx,30);assert.equal(ui.dy,25)
gesture('swipeEnd',[[50,350]],[[250,350]])
gesture('swipeMove',[[50,680]])
gesture('swipeEnd',[],[[50,680]])
assert.equal(ui.view,1);assert.equal(ui.dy,165)
gesture('swipeStart',[[100,350],[210,350]])
gesture('swipeMove',[[150,350],[180,350]])
gesture('swipeEnd',[],[[150,350],[180,350]])
assert.equal(ui.zoom,1);assert.equal(ui.dx,0);assert.equal(ui.dy,0)
gesture('swipeStart',[[170,300]])
gesture('swipeMove',[[170,341]])
gesture('swipeEnd',[],[[170,341]])
assert.equal(ui.view,1);assert.equal(ui.pull,0)
gesture('swipeStart',[[170,300]])
gesture('swipeMove',[[170,540]])
gesture('swipeEnd',[],[[170,540]])
assert.equal(ui.view,-1)
console.log('PASS: pinch focal point, single-finger handoff, pan limits, pinch reset, pull spring and dismiss')


