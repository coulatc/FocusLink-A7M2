const {JSDOM}=require('jsdom'),fs=require('fs'),assert=require('node:assert/strict')
const read=f=>fs.readFileSync('src/main/assets/'+f,'utf8')
const saved={}
let system={dark:false,accent:'#235783',bg:'#f8faff'}
let w,stops=0,joins=0
function boot(){
 w=new JSDOM(read('index.html'),{runScripts:'outside-only',pretendToBeVisual:true}).window
 w.Device={cameraWifi:()=>true,automatic:()=>true,saved:()=>'',fullscreen(){},landscape(){},poll(){},join(){joins++},stop(){stops++},
   appearance:()=>JSON.stringify({...saved,system}),
   setAppearance:(theme,wall,opacity,brightness,blur,palette)=>Object.assign(saved,{theme,wall,opacity,brightness,blur,palette}),
   pickImage(){saved.image='test';w.receive('wallpaper',['test',''])},
   removeImage(){delete saved.image}}
 w.eval(read('vue.js'));w.eval(read('remote.js')+';'+read('photos.js')+';'+read('app.js'))
}
const q=s=>w.document.querySelector(s),click=async s=>{q(s).click();await w.Vue.nextTick()}
;(async()=>{
 boot()
 await click('.tool')
 for(const [i,key] of ['dark','light','oled','md'].entries()){
   await click('.styles button:nth-child('+(i+1)+')')
   assert.equal(q('html').dataset.theme,key)
   assert.equal(saved.theme,key)
 }
 const accent=()=>q('html').style.getPropertyValue('--accent')
 await click('.swatches button:nth-child(2)')
 assert.equal(accent(),'#245bb5')
 await click('.customColor')
 const hex=q('.rgbPanel .line input')
 hex.value='ffff00';hex.dispatchEvent(new w.Event('change'))
 assert.equal(accent(),'#ffff00')
 assert.equal(q('html').style.getPropertyValue('--onaccent'),'#000')
 const red=q('.rgbPanel input[type=range]')
 red.value=30
 for(const e of ['input','change'])red.dispatchEvent(new w.Event(e))
 assert.equal(saved.palette,'#1eff00')
 hex.value='wrong';hex.dispatchEvent(new w.Event('change'))
 assert.equal(hex.value,'#1EFF00')
 await click('.syncColor:not(.customColor)')
 assert.equal(accent(),system.accent)
 system={dark:true,accent:'#b6ccff',bg:'#121419'}
 w.receive('systemColors',[]);await w.Vue.nextTick()
 assert.equal(accent(),system.accent)
 assert.equal(q('html').style.colorScheme,'dark')
 await click('.styles button:first-child')
 assert.equal(accent(),'')
 await click('.styles button:last-child')
 await click('.picture')
 for(const [i,input] of [...w.document.querySelectorAll('.adjust input')].entries()){
   input.value=[61,124,7][i]
   for(const e of ['input','change'])input.dispatchEvent(new w.Event(e))
 }
 assert.deepEqual(saved,{theme:'md',palette:'system',image:'test',wall:true,opacity:61,brightness:124,blur:7})
 w.close();boot()
 assert.equal(q('html.withWall').dataset.theme,'md')
 assert.equal(accent(),system.accent)
 assert.equal(q('html').style.getPropertyValue('--blur'),'7px')
 await click('.tool');await click('.adjust .text')
 assert.equal(saved.blur,0)
 assert(q('.adjust .removeWall'))
 await click('.looks .switch input')
 assert(!q('.adjust input')&&q('.removeWall'))
 await click('.removeWall')
 assert(!q('.withWall')&&!saved.image)
 await click('.prefs .tool')
 await click('.camera')
 assert(q('.camera[aria-expanded=true]')&&!q('.signal'))
 const beforeCancel=stops
 w.receive('status',['正在连接相机热点…']);await w.Vue.nextTick()
 assert.equal(q('.camera [role=status]').textContent,'正在连接相机热点…')
 await click('.camera [role=status]')
 assert(q('.camera[aria-expanded=false]'))
 assert.equal(stops,beforeCancel+1)
 w.receive('joining',[]);await w.Vue.nextTick()
 assert(q('.camera[aria-expanded=true]'))
 await click('.camera')
 assert.equal(stops,beforeCancel+2)
 assert.equal(joins,1)
 await click('.camera')
 assert.equal(joins,2)
 w.receive('ready',[0,'remote',true]);await w.Vue.nextTick()
 assert(q('.dock .paramStatus')&&q('.gridChoice'))
 q('.gridChoice svg').dispatchEvent(new w.MouseEvent('click',{bubbles:true}));await w.Vue.nextTick()
 assert(q('.optionMask'))
 w.goBack()
 w.receive('controls',[['actTakePicture'],[],{},'','',null]);await w.Vue.nextTick()
 assert(!q('.paramStatus')&&q('.gridChoice'))
 assert(!q('.connectionInfo'))
 for(const wide of [false,true]){
   if(wide)await click('.enlarge')
   await click('[aria-label="相机参数"]')
   assert.equal(q('.sheetBg').classList.contains('landPanel'),wide)
   assert(q('.slidePanel-enter-from .sheet'))
   await click('.sheet .line button')
   assert(q('.slidePanel-leave-active'))
   await new Promise(resolve=>setTimeout(resolve,380))
   assert(!q('.sheetBg'))
 }
 console.log('Appearance and panel tests passed')
})().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>w?.close())


