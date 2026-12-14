const fs=require('fs'),vm=require('vm'),assert=require('node:assert/strict')
const mix=vm.runInNewContext(fs.readFileSync('src/main/assets/remote.js','utf8')+';remote',{Device:{action:(...a)=>calls.push(a),fullscreen(){},landscape(){}}})
const calls=[],u={...mix.data(),busy:false,act:(...args)=>calls.push(args)}
for(const [k,f] of Object.entries(mix.methods))u[k]=f.bind(u)
for(const [k,f] of Object.entries(mix.computed))Object.defineProperty(u,k,{get:f.bind(u)})
u.cameraEvent('controls',[['setExposureCompensation'],[],{IsoSpeedRate:{now:'100',values:['AUTO','100','200'],enabled:true},FNumber:{now:'4',values:['4'],enabled:false}},'','',[0,9,-9,1]])
u.expand(true)
assert(!u.dial)
u.dialKey='EV'
assert.equal(u.dial.key,'EV')
const event=clientY=>({clientY,button:0,pointerId:1,currentTarget:{setPointerCapture(){},getBoundingClientRect(){return {top:0,height:440}}}})
u.dialStart(event(220));u.dialMove(event(271))
assert.equal(calls.length,0)
assert.equal(u.dialText(u.dial,u.dial.values[Math.round(u.dialPosition)]),'+1.0')
assert.equal(u.ticks.find(t=>t.dy===0).label,'')
assert.equal(u.ticks.find(t=>t.dy===51).label,'0.0')
assert.equal(u.ticks.find(t=>t.dy===17).major,false)
u.dialEnd(event(271));assert.deepEqual(calls.pop(),['ev',3])
u.cameraEvent('done',[])
u.dialKey='IsoSpeedRate';u.dialStart(event(202));u.dialEnd(event(202))
assert.deepEqual(calls.pop(),['option/IsoSpeedRate',2])
u.cameraEvent('done',[]);u.dialKey='FNumber';assert(!u.dial)
u.cameraEvent('state',['IDLE','75%']);assert.equal(u.batteryPercent,75);u.cameraEvent('state',['IDLE','3/4']);assert.equal(u.batteryPercent,75)
console.log('PASS: EV drag, tap ISO, read-only aperture, battery')


u.expand(false)
for(const scale of [3,2]){
  u.ev=[0,9,-9,scale===3?1:2]
  const dial=u.dialItems.find(d=>d.key==='EV')
  assert.equal(dial.values.length,19)
  u.menu={key:'EV',raw:dial.values}
  u.pick(9+scale)
  assert.deepEqual(calls.pop(),['ev',scale])
  u.cameraEvent('done',[])
}
assert.equal(u.shortValue('WhiteBalance','Fluorescent: Day White'),'日白')
assert.equal(u.quickTitle('WhiteBalance','荧光灯 · 暖白','WB'),'荧光灯')
assert.equal(u.label('WhiteBalance','Auto WB'),'AUTO')
assert.equal(u.shortValue('WhiteBalance','Auto WB'),'AUTO')
assert.equal(u.dialText({key:'WhiteBalance'},'Auto WB'),'AUTO')
u.ev=[-15,15,-15,1]
u.expand(true)
u.dialKey='EV'
assert.equal(u.dialPosition,0)
assert.equal(u.dialText(u.dial,u.dial.values[0]),'-5.0')
assert.equal(u.dialText(u.dial,u.dial.values[30]),'+5.0')
u.setDial(15)
assert.deepEqual(calls.pop(),['ev',15])
assert.equal(u.dialPosition,30)
