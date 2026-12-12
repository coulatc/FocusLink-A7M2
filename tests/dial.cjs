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
const touch=x=>({clientX:x,button:0,pointerId:3,currentTarget:{setPointerCapture(){},getBoundingClientRect(){return {left:0,width:200}}}})
for(const scale of [3,2]){
  u.ev=[0,9,-9,scale===3?1:2]
  u.evStart(touch(100))
  for(let i=-9;i<=9;i++){
    u.evMove(touch(100+i*10))
    assert.equal(u.evPreview,i)
  }
  for(const sign of [-1,1]){
    u.evMove(touch(100+sign*(scale*10-6)))
    assert.equal(u.evPreview,sign*scale)
    u.evMove(touch(100+sign*(scale*10-8)))
    assert.equal(u.evPreview,sign*(scale-1))
  }
  assert.equal(calls.length,0)
  u.evEnd(touch(100+scale*10-6));assert.deepEqual(calls.pop(),['ev',scale])
  u.cameraEvent('done',[])
}
console.log('PASS: integer magnets, live preview, release once, all third and half stops accessible')

assert.equal(u.label('WhiteBalance','Auto WB'),'AUTO')
assert.equal(u.shortValue('WhiteBalance','Auto WB'),'AUTO')
assert.equal(u.dialText({key:'WhiteBalance'},'Auto WB'),'AUTO')
