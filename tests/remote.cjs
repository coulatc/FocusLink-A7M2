// Run with node tests/remote.cjs from the project directory. No network or camera.
const fs=require('fs'),vm=require('vm'),assert=require('node:assert/strict')
const calls=[]
const mix=vm.runInNewContext(fs.readFileSync('src/main/assets/remote.js','utf8')+';remote',{
 Device:{cancelShots:()=>calls.push('cancel'),volume:on=>calls.push(on)},clearTimeout(){},setTimeout(){}
})
const ui={...mix.data(),busy:false,act:(key,i)=>calls.push([key,i])}
for(const [name,fn] of Object.entries(mix.methods))ui[name]=fn.bind(ui)
for(const [name,fn] of Object.entries(mix.computed))Object.defineProperty(ui,name,{get:fn.bind(ui)})
ui.cameraEvent('controls',[['actTakePicture','setExposureCompensation'],['setIsoSpeedRate'],{},'SR','',[0,15,-15,1]])
assert(ui.shutterReady)
assert.deepEqual([...ui.inactiveParams],['IsoSpeedRate'])
ui.volumeToggle();ui.cameraEvent('volume',[])
assert.deepEqual(calls.pop(),['series/0/1/1',0])
ui.cameraEvent('done',[]);ui.delay=3;ui.scheme='interval';ui.countShots=2
ui.fire();assert.deepEqual(calls.pop(),['series/3/2/5',0])
ui.cameraBack();assert.equal(calls.pop(),'cancel')
ui.cameraEvent('done',[]);ui.scheme='bracket';ui.delay=0;ui.fire()
assert.deepEqual(calls.pop(),['series/0/1/1',1])
ui.cameraEvent('done',[]);ui.lockUI=true;ui.fire();assert.equal(calls.length,1)
ui.cameraBack();ui.cameraEvent('controls',[['actTakePicture'],[],{},'','',null])
assert.equal(ui.scheme,'single')
ui.cameraEvent('state',['MovieRecording','75%']);assert(!ui.shutterReady)
const frame={data:new Uint8ClampedArray(4*36)}
frame.data.fill(255);frame.data.fill(0,0,4*18)
let bars=0
ui.$refs={hist:{getContext:()=>({clearRect(){},fillRect(){bars++}})}}
ui.zebra=ui.peaking=ui.hist=true
ui.analyze({getImageData:()=>frame,putImageData(){}},6,6)
assert.equal(bars,64);assert(frame.data.includes(151));assert(frame.data.includes(94))
console.log('PASS: camera controls, timer, shutter lock, unavailable APIs, histogram, peaking, zebra')
