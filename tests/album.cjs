const {JSDOM}=require('jsdom'),fs=require('fs'),assert=require('assert')
const read=f=>fs.readFileSync('src/main/assets/'+f,'utf8')
const {window:w}=new JSDOM(read('index.html'),{runScripts:'outside-only',pretendToBeVisual:true})
const wait=ms=>new Promise(r=>setTimeout(r,ms))
w.Device={cameraWifi:()=>true,automatic:()=>true,saved:()=>'',action(){},inspect(){},fullscreen(){},stop(){}}
const timers=[]
let polls=0
w.Device.poll=()=>polls++
w.setInterval=fn=>timers.push(fn)
w.eval(read('vue.js'));w.eval(read('remote.js')+';'+read('photos.js')+';'+read('app.js'))
;(async()=>{
const q=s=>w.document.querySelector(s)
w.receive('ready',[12,'card'])
for(let i=0;i<12;i++)w.receive('item',[i,'IMG'+i,'',i<6?'2026-11-27':'2026-11-29'])
w.receive('page',[12]);w.receive('done',[])
await wait(50)
assert(!q('.albumBar .power'))
for(const tick of timers)tick()
assert.equal(polls,0)
assert.equal(q('.albumBar .cameraTitle span').textContent,'已连接')
q('[aria-label="照片布局"]').click();await wait(30)
assert.equal(w.document.querySelectorAll('[role=option]').length,3)
q('[role=option]').click();await wait(40)
assert(q('.gallery').style.gridTemplateColumns.includes('repeat(2'))
const evStart=new w.Event('touchstart',{bubbles:true})
evStart.touches=[{clientX:100,clientY:200}]
q('[data-photo="1"]').dispatchEvent(evStart);await wait(450)
q('[data-photo="1"]').dispatchEvent(new w.Event('touchend',{bubbles:true}))
q('.day button').click();await wait(30)
assert.equal(w.document.querySelectorAll('.tile.chosen').length,6)
q('.day button').click();await wait(500)
assert(!q('.tile.chosen'))
let before=q('[data-photo="7"]')
before.click();await wait(80)
assert(q('.viewerBar').textContent.includes('IMG7'))
let stage=q('.stage')
function touch(name,x){
 const ev=new w.Event(name,{bubbles:true,cancelable:true})
 ev.touches=ev.changedTouches=[{clientX:x,clientY:210}];stage.dispatchEvent(ev)
}
touch('touchstart',320);touch('touchmove',170);await wait(20)
assert(q('.stage.moving'))
touch('touchend',70);await wait(80)
assert(q('.viewerBar').textContent.includes('IMG8'))
w.goBack();await wait(350)
assert(!q('.viewer'));assert.equal(q('[data-photo="7"]'),before)
console.log('PASS: actual Vue template, drag, swipe, close, retained gallery nodes')
w.close()
})().catch(e=>{console.error(e);process.exit(1)})



