const parameterNames={ShootMode:'拍摄模式',ExposureMode:'曝光模式',IsoSpeedRate:'ISO',FNumber:'光圈',ShutterSpeed:'快门速度',WhiteBalance:'白平衡',FocusMode:'对焦模式',FlashMode:'闪光灯',StillSize:'照片尺寸',StillQuality:'照片画质',PostviewImageSize:'回传尺寸',SelfTimer:'相机自拍延时'}
const cameraDefaults=()=>({
 available:[],supported:[],options:{},program:'',flashes:'',state:'',battery:'',panel:'',menu:null,live:false,wide:false,usbTransfer:'',usbAf:'',
 peaking:false,zebra:false,hist:false,gridMode:0,mag:1,panX:0,panY:0,lockUI:false,volume:false,
 delay:0,countShots:5,interval:5,bracket:1,scheme:'single',remaining:0,progress:0,sequence:false,
 shotUrl:'',review:false,autoReview:true,af:null,afPulse:0,aspect:1.5,limit:235,sensitivity:65,
 dialKey:'',dragDial:null,settingDial:null,dialQueue:[],afterDial:null,initializing:false,previewPending:false,previewPaused:false
})
const remote={
 data:cameraDefaults,
 computed:{
   canResume(){return !this.live&&!this.previewPending&&!this.initializing&&!this.busy&&!this.lockUI&&!this.sequence},
   batteryPercent(){
     if(!this.battery)return null
     const [n,d]=this.battery.split('/')
     return d?Math.round(100*Number(n)/Number(d)):parseInt(n)
   },
   dialItems(){
     const out=[]
     for(const [key,title] of Object.entries({WhiteBalance:'WB',FocusMode:'对焦',EV:'EV',ShutterSpeed:'快门',IsoSpeedRate:'ISO',FNumber:'光圈'})){
       if(key==='EV'){
         if(!this.ev)continue
         const [now,max,min]=this.ev
         out.push({key,title,now,values:Array.from({length:max-min+1},(_,i)=>min+i),editable:this.has('setExposureCompensation')&&max>min,step:17})
       }else{
         const o=this.options[key]
         if(o)out.push({key,title,now:o.now,values:o.values,editable:o.enabled&&o.values.length>1,
           step:key==='WhiteBalance'?46:key==='FocusMode'?40:18})
       }
     }
     return out
   },
   dial(){return this.dialItems.find(d=>d.key===this.dialKey&&d.editable)},
   dialPosition(){
     const d=this.dial
     if(!d)return 0
     if(this.dragDial?.key===d.key)return this.dragDial.pos
     const value=this.dialValue(d.key,d.now)
     return Math.max(0,d.values.indexOf(value))
   },
   ticks(){
     const d=this.dial
     if(!d)return []
     const pos=this.dialPosition,center=Math.round(pos),list=[]
     for(let i=Math.max(0,center-11);i<=Math.min(d.values.length-1,center+11);i++){
       const major=d.key==='EV'?d.values[i]%this.evScale===0:d.step>=40||i%3===0
       const dy=(pos-i)*d.step
       list.push({i,dy,major,label:major&&Math.abs(dy)>=(d.step>=40?31:16)?this.dialText(d,d.values[i]):''})
     }
     return list
   },
   quickKeys(){return ['ExposureMode','FNumber','ShutterSpeed','IsoSpeedRate','WhiteBalance','ShootMode','SelfTimer'].filter(k=>this.options[k]).slice(0,4)},
   schemes(){return !this.usb&&this.ev&&this.has('setExposureCompensation')?['单张','间隔拍摄','包围曝光']:['单张','间隔拍摄']},
   recording(){return this.has('stopMovieRec')||this.state==='MovieRecording'},
   shutterReady(){return this.has('actTakePicture')&&!this.usbTransfer&&!this.busy&&!this.lockUI&&!this.recording&&!this.review&&!this.panel&&!this.menu},
   usbFocusAction(){return this.usb&&['focus','release'].includes(this.op)},
   shutterBusy(){return !!(this.usbTransfer||(this.busy&&!this.usbFocusAction)||this.settingDial||this.sequence||['StillCapturing','NotReady','ContentsTransfer','Saving','MovieSaving','Busy'].includes(this.state))},
   statusText(){
     if(this.usbTransfer)return '接收 '+this.usbTransfer
     if(this.recording)return '录像中'
     if(!this.state||this.state==='IDLE'||this.shutterBusy)return ''
     return this.state
   },
   shotLabel(){return this.scheme==='single'?'单张':this.scheme==='interval'?this.countShots+' 张 · '+this.interval+' 秒':'包围 ±'+this.bracket+' EV'},
   evScale(){return this.ev?.[3]===1?3:2},
   evPreview(){return this.dialValue('EV',this.ev?.[0])},
   evText(){return this.ev?this.dialText({key:'EV'},this.evPreview):''},
   gridName(){return ['构图线','九宫格','黄金分割','对角线'][this.gridMode]},
   allNames(){return parameterNames},
   inactiveParams(){return Object.keys(parameterNames).filter(k=>!this.options[k]&&this.supported.includes('set'+k))},
   planTotal(){return this.scheme==='bracket'?3:this.scheme==='interval'?this.countShots:1}
 },
 methods:{
   commitEv(v){
     if(this.busy||!this.ev||!this.has('setExposureCompensation')||v<this.ev[2]||v>this.ev[1])return
     this.queueDial('EV',v)
   },
   dialValue(key,confirmed){
     const next=this.dialQueue.find(item=>item.key===key)
     return next?next.value:this.settingDial?.key===key?this.settingDial.value:confirmed
   },
   queueDial(key,value){
     const d=this.dialItems.find(item=>item.key===key)
     if(!d?.editable||this.dialValue(key,d.now)===value)return
     this.dialQueue=this.dialQueue.filter(item=>item.key!==key)
     this.dialQueue.push({key,value})
     if(!this.settingDial){this.note='';this.sendDial()}
   },
   sendDial(){
     // Keep one request in flight and resolve indices against the latest camera choices.
     while(this.dialQueue.length){
       const item=this.dialQueue.shift(),{key,value}=item
       const d=this.dialItems.find(o=>o.key===key)
       if(d?.now===value)continue
       const index=d?.values.indexOf(value)
       if(!d?.editable||index<0){this.note='相机当前模式不支持该档位';continue}
       this.settingDial=item
       if(key==='EV')Device.action('ev',value)
       else Device.action('option/'+key,index)
       return
     }
     if(this.afterDial){
       const {key,index}=this.afterDial
       this.afterDial=null
       if(this.note){this.sequence=false;this.remaining=0;this.busy=false;return}
       Device.action(key,index)
     }
   },
   dialText(d,v){
     if(d.key==='WhiteBalance')return this.label(d.key,v).replace(' · ','\n')
     if(d.key==='EV')return (v>0?'+':'')+(v/this.evScale).toFixed(1)
     return this.label(d.key,v)
   },
   dialStart(e){
     if(this.busy||!this.dial||this.dragDial||e.button!==0)return
     e.currentTarget.setPointerCapture(e.pointerId)
     const pos=this.dialPosition
     this.dragDial={key:this.dial.key,id:e.pointerId,y:e.clientY,start:pos,pos,values:this.dial.values.slice(),moved:false}
   },
   dialMove(e){
     const g=this.dragDial,d=this.dial
     if(!g||g.id!==e.pointerId||d?.key!==g.key)return
     const diff=e.clientY-g.y
     if(Math.abs(diff)>4)g.moved=true
     if(g.moved)g.pos=Math.max(0,Math.min(g.values.length-1,g.start+diff/d.step))
   },
   dialEnd(e){
     this.dialMove(e)
     const g=this.dragDial,d=this.dial
     if(!g||g.id!==e.pointerId)return
     this.dragDial=null
     if(d?.key!==g.key)return
     const b=e.currentTarget.getBoundingClientRect()
     const index=Math.round(g.moved?g.pos:g.start+(b.top+b.height/2-e.clientY)/d.step)
     this.setDial(g.values[index])
   },
   setDial(value){
     const d=this.dial
     if(this.busy||!d||!d.values.includes(value))return
     this.queueDial(d.key,value)
   },
   dropdown(e,key){
     const option=this.options[key]
     let values,selected
     let raw=option?.values.slice()
     if(key==='EV'){
       const dial=this.dialItems.find(d=>d.key==='EV')
       if(this.busy||!dial?.editable)return
       raw=dial.values
       selected=raw.indexOf(this.evPreview)
       values=raw.map(v=>this.dialText(dial,v)+' EV')
     }else if(option){
       if(this.busy||!option.enabled||option.values.length<2)return
       values=option.values.map(v=>this.label(key,v))
       selected=option.values.indexOf(this.dialValue(key,option.now))
     }else if(key==='columns'){
       values=['大图 · 2 列','标准 · 3 列','紧凑 · 4 列'];selected=this.columns-2
     }else if(key==='scheme'){
       values=this.schemes;selected=['single','interval','bracket'].indexOf(this.scheme)
     }else if(key==='grid'){
       values=['关闭','九宫格','黄金分割','对角线'];selected=this.gridMode
     }else if(key==='bracket'){
       values=['±1 EV','±2 EV','±3 EV'];selected=this.bracket-1
     }else return
     const rect=e.currentTarget.getBoundingClientRect()
     const width=Math.min(innerWidth-24,Math.max(key==='WhiteBalance'?210:170,rect.width,Math.min(265,Math.max(...values.map(v=>String(v).length))*9+62)))
     const left=Math.max(12,Math.min(innerWidth-width-12,rect.right-width))
     const below=innerHeight-rect.bottom-18,above=rect.top-55
     const up=below<Math.min(224,values.length*44+12)&&above>below
     const style={left:left+'px',width:width+'px',maxHeight:Math.max(80,Math.min(286,up?above:below))+'px',
       [up?'bottom':'top']:(up?innerHeight-rect.top+6:rect.bottom+6)+'px',transformOrigin:up?'bottom':'top'}
     this.menu={key,values,selected,style,raw}
     this.$nextTick(()=>{
       const list=this.$refs.menuList
       if(list&&selected>=0)list.scrollTop=Math.max(0,selected*44-list.clientHeight/2+26)
     })
   },
   pick(i){
     const {key,raw}=this.menu;this.menu=null
     if(key==='EV')this.commitEv(raw[i])
     else if(key==='columns'){this.columns=i+2;this.$nextTick(this.loadNearEnd)}
     else if(this.usb&&key==='IsoSpeedRate')this.queueDial(key,raw[i])
     else if(key==='scheme')this.scheme=['single','interval','bracket'][i]
     else if(key==='grid')this.gridMode=i
     else if(key==='bracket')this.bracket=i+1
     else if(!this.busy){
       const opt=this.options[key],idx=opt?.values.indexOf(raw[i])
       if(opt?.enabled&&idx>=0&&opt.now!==raw[i])this.act('option/'+key,idx)
     }
   },
   has(name){return this.available.includes(name)},
   clearRemote(){
     if(this.wide)this.expand(false)
     if(this.volume)Device.volume(false)
     clearTimeout(this.reviewTimer);clearTimeout(this.focusTimer)
     this.renderToken=(this.renderToken||0)+1;this.imageBusy=false
     Object.assign(this,cameraDefaults())
   },
   cameraEvent(key,a){
     switch(key){
       case 'newOption':this.options[a[0]]=a[1];break
       case 'metadata':[this.supported,this.program,this.flashes]=a;break
       case 'controls':
         [this.available,this.supported,this.options,this.program,this.flashes,this.ev]=a
         this.initializing=false
         this.focus=this.has('actHalfPressShutter')
         if((!this.ev||!this.has('setExposureCompensation'))&&this.scheme==='bracket')this.scheme='single'
         break
       case 'state':[this.state,this.battery]=a;break
       case 'usbHalf':this.locked=a[0];break
       case 'usbAf':this.flashAf(a[0]);break
       case 'usbTransfer':this.usbTransfer=a[0];break
       case 'value':if(this.options[a[0]])this.options[a[0]].now=a[1];break
       case 'evIndex':if(this.ev)this.ev[0]=a[0];break
       case 'previewStarting':this.previewPending=true;this.previewPaused=false;break
       case 'live':
         this.previewPaused=!a[0]&&a[1]==='paused'
         this.live=a[0];this.previewPending=false;this.renderToken=(this.renderToken||0)+1;this.imageBusy=false
         if(!this.live){this.af=null;this.fingers=null;this.resetMag()}
         break
       case 'frame':this.paintFrame(a[0]);break
       case 'volume':if(this.shutterReady&&this.volume)this.fire();break
       case 'remaining':this.remaining=a[0];break
       case 'progress':this.progress=a[0];break
       case 'shot':
         this.shotUrl=a[0]
         if(this.autoReview&&this.scheme==='single'){
           this.review=true;clearTimeout(this.reviewTimer)
           this.reviewTimer=setTimeout(()=>this.review=false,2600)
         }
         break
       case 'done':
         if(this.settingDial){this.settingDial=null;this.sendDial();return true}
         this.sequence=false;this.remaining=0;break
     }
   },
   keyValue(d){
     return d.key===this.dial?.key?d.values[Math.round(this.dialPosition)]:this.dialValue(d.key,d.now)
   },
   quickTitle(k,v,title){
     return k==='WhiteBalance'&&this.label(k,v).startsWith('荧光灯 · ')?'荧光灯':title
   },
   shortValue(k,v){
     const text=this.label(k,v)
     return k==='WhiteBalance'?text.replace(/^荧光灯 · /,''):text
   },
   label(k,v){
     if(k==='WhiteBalance'){
       const wb={Daylight:'日光',Shade:'阴影',Cloudy:'阴天',Incandescent:'白炽灯',Flash:'闪光灯','Color Temperature':'色温','Underwater Auto':'水下自动'}
       if(wb[v])return wb[v]
       if(v==='Fluorescent')return '荧光灯'
       if(String(v).startsWith('Fluorescent'))return v.replace(/^Fluorescent:?\s*/,'荧光灯 · ').replace('Warm White','暖白').replace('Cool White','冷白').replace('Day White','日白').replace('Daylight','日光')
     }
     if(k==='FocusMode')return ({'Manual Focus':'手动对焦','Single-shot AF':'单次 AF','Continuous AF':'连续 AF'})[v]||v
     if(k==='ExposureMode')return ({'Program Auto':'P','Aperture Priority':'A','Shutter Priority':'S','Manual Exposure':'M','Intelligent Auto':'AUTO'})[v]||v
     if(k==='FNumber'&&!/^f/i.test(v))return 'F'+v
     if(k==='SelfTimer')return +v?v+' 秒':'关闭'
     return ({still:'照片',movie:'视频',intervalstill:'间隔照片',audio:'录音',Original:'原图','Auto WB':'AUTO'})[v]||v
   },
   fire(){
     if(!this.shutterReady)return
     const n=this.scheme==='interval'?Number(this.countShots):1
     const gap=this.scheme==='interval'?Number(this.interval):1
     if(!Number.isInteger(n)||n<1||n>999||!Number.isInteger(gap)||gap<1||gap>3600||!Number.isInteger(this.delay)||this.delay<0||this.delay>3600){
       this.note='请检查倒计时、间隔和张数';this.panel='plan';return
     }
     this.progress=0;this.remaining=this.delay;this.sequence=true
     this.act('series/'+this.delay+'/'+n+'/'+gap,this.scheme==='bracket'?this.bracket:0)
   },
   cancelSeries(){
     if(this.afterDial?.key.startsWith('series/')){
       this.afterDial=null;this.busy=false;this.sequence=false;this.remaining=0;return
     }
     Device.cancelShots()
   },
   volumeToggle(){this.volume=!this.volume;Device.volume(this.volume)},
   expand(on){
     this.dragDial=null;this.dialKey=''
     this.wide=on;this.panel='';this.lockUI=false
     Device.fullscreen(on);Device.landscape(on)
   },
   cameraBack(){
     if(this.usbTransfer)return true
     if(this.menu){this.menu=null;return true}
     if(this.review){this.review=false;return true}
     if(this.lockUI){this.lockUI=false;return true}
     if(this.panel){this.panel='';return true}
     if(this.sequence){this.cancelSeries();return true}
     if(this.wide){this.expand(false);return true}
     if(this.recording){this.note='请先停止录像';return true}
     return false
   },
   resumePreview(){
     if(!this.canResume)return
     this.previewPending=true
     this.act('resume')
   },
   liveStart(e){
     const b=e.currentTarget.getBoundingClientRect(),t=e.touches[0],u=e.touches[1]
     this.fingers={b,live:this.live,x:t.clientX,y:t.clientY,px:this.panX,py:this.panY,z:this.mag,
       span:u?Math.max(1,Math.hypot(t.clientX-u.clientX,t.clientY-u.clientY)):0}
   },
   liveMove(e){
     const f=this.fingers;if(!f||this.lockUI||!f.live)return
     const t=e.touches[0],u=e.touches[1]
     if(u&&f.span)this.mag=Math.max(1,Math.min(6,f.z*Math.hypot(t.clientX-u.clientX,t.clientY-u.clientY)/f.span))
     const bound=(v,d)=>Math.max(-d,Math.min(d,v))
     this.panX=bound(f.px+(u?0:t.clientX-f.x),f.b.width*(this.mag-1)/2)
     this.panY=bound(f.py+(u?0:t.clientY-f.y),f.b.height*(this.mag-1)/2)
   },
   flashAf(text){
     clearTimeout(this.focusTimer)
     this.usbAf=text
     this.focusTimer=setTimeout(()=>this.usbAf='',text==='机身区域对焦中'?2800:1200)
   },
   liveEnd(e){
     const f=this.fingers;this.fingers=null
     e.preventDefault()
     if(!f||f.span||this.busy||this.lockUI||f.live!==this.live)return
     const t=e.changedTouches[0]
     if(Math.hypot(t.clientX-f.x,t.clientY-f.y)>10)return
     const x=(t.clientX-f.b.left)/f.b.width,y=(t.clientY-f.b.top)/f.b.height
     const pos=(v,p,d)=>Math.min(1000,Math.max(0,Math.round(1000*(.5+(v-.5-p/d)/this.mag))))
     if(x<0||x>1||y<0||y>1)return
     if(!this.live){this.resumePreview();return}
     if(this.usb){
       if(this.usbTransfer||this.settingDial||this.sequence){this.flashAf('请等待相机操作完成');return}
       if(this.locked){this.flashAf('请先解除半按');return}
       if(!this.focus){this.flashAf('请切换自动对焦');return}
       this.flashAf(this.has('setTouchAFPosition')?'正在移动对焦点':'机身区域对焦中')
       Device.touchFocus(pos(x,this.panX,f.b.width)*1001+pos(y,this.panY,f.b.height))
       return
     }
     if(!this.has('setTouchAFPosition'))return
     this.af={left:x*100+'%',top:y*100+'%'}
     this.afPulse++
     Device.touchFocus(pos(x,this.panX,f.b.width)*1001+pos(y,this.panY,f.b.height))
     clearTimeout(this.focusTimer);this.focusTimer=setTimeout(()=>this.af=null,700)
   },
   resetMag(){this.mag=1;this.panX=this.panY=0},
   paintFrame(data){
     if(this.imageBusy||this.review||document.hidden)return
     const canvas=this.$refs.live
     if(!canvas)return
     const img=new Image(),token=this.renderToken
     this.imageBusy=true
     img.onerror=()=>{if(token===this.renderToken)this.imageBusy=false}
     img.onload=()=>{
       if(token!==this.renderToken)return
       this.imageBusy=false
       const w=img.naturalWidth,h=img.naturalHeight
       if(!w||!h||!canvas.isConnected)return
       if(canvas.width!==w||canvas.height!==h){canvas.width=w;canvas.height=h}
       const first=!this.live
       this.aspect=w/h;this.live=true;this.previewPending=false
       const ctx=canvas.getContext('2d',{willReadFrequently:true})
       ctx.drawImage(img,0,0)
       if(first)Device.firstFrame?.()
       if(this.peaking||this.zebra||this.hist)this.analyze(ctx,w,h)
     }
     img.src='data:image/jpeg;base64,'+data
   },
   analyze(ctx,w,h){
     const pixels=ctx.getImageData(0,0,w,h),d=pixels.data,bins=new Uint32Array(64)
     const lum=new Uint8Array(w*h)
     const peak=this.peaking,stripes=this.zebra,cut=this.limit,threshold=this.sensitivity
     for(let i=0,j=0;i<lum.length;i++,j+=4){
       const l=lum[i]=(54*d[j]+183*d[j+1]+19*d[j+2])>>8
       bins[l>>2]++
       if(peak&&i>w&&i%w&&Math.abs(l-lum[i-w])+Math.abs(l-lum[i-1])>threshold){
         d[j]=40;d[j+1]=255;d[j+2]=151
       }else if(stripes&&l>=cut&&((i%w+Math.floor(i/w))%12)<5){
         d[j]=250;d[j+1]=94;d[j+2]=22
       }
     }
     if(peak||stripes)ctx.putImageData(pixels,0,0)
     const chart=this.$refs.hist
     if(this.hist&&chart){
       const c=chart.getContext('2d');c.clearRect(0,0,192,84)
       const max=Math.max(...bins,1)
       bins.forEach((value,j)=>{c.fillStyle=j>=59?'#ff8753':'#ebeff2';const y=Math.sqrt(value/max)*80;c.fillRect(j*3,84-y,2.6,y)})
     }
   }
 }
}
