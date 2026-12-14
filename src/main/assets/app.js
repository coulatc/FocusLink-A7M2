const wallDefaults={opacity:45,brightness:90,blur:0}
const palettes={purple:['鸢尾紫','#6750a4'],blue:['湖蓝','#245bb5'],teal:['青碧','#006b65'],green:['苔绿','#446622'],orange:['琥珀','#954700'],rose:['玫瑰','#a33460']}
const isHex=value=>/^#[0-9a-f]{6}$/i.test(value)
const channels=value=>value.slice(1).match(/../g).map(v=>parseInt(v,16))
const rgbHex=rgb=>'#'+rgb.map(n=>n.toString(16).padStart(2,'0')).join('')
function readStyle(){
   const defaults={theme:'dark',image:'',wall:false,palette:'purple',custom:'#6750a4',system:{},...wallDefaults}
   try{return {...defaults,...JSON.parse(Device.appearance())}}catch{return defaults}
}
const appearance={
 data:()=>({linkMode:'auto',wired:!!Device.usbPresent?.(),usb:false,look:readStyle(),palettes,tab:'look',picking:false,wallError:'',
   themes:[['dark','Dark','#111315','#303338','#ff875d'],['light','Light','#f5f6f8','#fff','#e45720'],['oled','OLED','#000','#171717','#ff9553'],['md','Material Design','#f9f8ff','#e5def9','#6750a4']],
   adjustments:[['opacity','不透明度',0,100,'%'],['brightness','亮度',20,160,'%'],['blur','模糊',0,24,' px']]
 }),
 computed:{
   manual(){return isHex(this.look.palette)},
   rgb(){return channels(this.look.custom)},
   mdColors(){
     const s=this.look,p=s.palette==='system'?s.system:{},dark=!!p.dark
     if(this.manual){
       const [r,g,b]=channels(s.palette).map(n=>n<11?n/3294.6:((n/255+.055)/1.055)**2.4)
       const light=.2126*r+.7152*g+.0722*b>.179
       return {accent:s.palette,onaccent:light?'#000':'#fff',strong:light?'#202124':s.palette}
     }
     return {accent:palettes[s.palette]?.[1]||p.accent||(dark?'#cfbcff':'#6750a4'),
       onaccent:p.onaccent||(dark?'#381e72':'#fff'),ink:p.ink||(dark?'#eeeaf3':'#1d1b23'),muted:p.muted||(dark?'#ccc4d4':'#615c6c'),
       ...(dark?{positive:'#99dcb3'}:{}),
       ...(p.bg?{bg:p.bg}:{}),...(p.tint?{tint:p.tint}:{})}
   },
   imageUrl(){return this.look.image?'url("https://preview.invalid/background?v='+this.look.image+'")':'none'}
 },
 mounted(){this.paintStyle()},
 methods:{
   paintStyle(){
     const root=document.documentElement,s=this.look
     root.dataset.theme=s.theme
     root.style.colorScheme=s.theme==='md'&&s.palette==='system'&&s.system.dark?'dark':''
     for(const key of ['accent','onaccent','ink','muted','positive','bg','tint','strong']){
       const color=s.theme==='md'&&this.mdColors[key]
       if(color)root.style.setProperty('--'+key,color)
       else root.style.removeProperty('--'+key)
     }
     root.classList.toggle('withWall',!!(s.wall&&s.image))
     root.style.setProperty('--wall',this.imageUrl)
     root.style.setProperty('--opacity',s.opacity/100)
     root.style.setProperty('--brightness',s.brightness/100)
     root.style.setProperty('--blur',s.blur+'px')
   },
   saveStyle(changes={}){
     const s=Object.assign(this.look,changes)
     this.paintStyle()
     Device.setAppearance?.(s.theme,s.wall,s.opacity,s.brightness,s.blur,s.palette)
   },
   colorRamp(i){
     const a=this.rgb.slice();a[i]=0
     const from=rgbHex(a);a[i]=255
     return 'linear-gradient(to right,'+from+','+rgbHex(a)+')'
   },
   changeChannel(i,value){
     const rgb=this.rgb.slice();rgb[i]=Number(value)
     this.look.custom=this.look.palette=rgbHex(rgb);this.paintStyle()
   },
   applyHex(input){
     const hex='#'+input.value.trim().replace(/^#/,'').toLowerCase()
     if(isHex(hex))this.saveStyle({palette:hex,custom:hex})
     input.value=this.look.custom.toUpperCase()
   },
   chooseWall(){this.wallError='';this.picking=true;Device.pickImage()},
   resetWall(){this.saveStyle(wallDefaults)},
   removeWall(){Device.removeImage();this.wallError='';this.saveStyle({wall:false,image:''})}
 }
}
Vue.createApp({
 components:{
   CameraPower:{
     props:['level','percent'],
     template:`<small class="power" :class="{low:percent!=null&&percent<=25}" :aria-label="'相机电量 '+(level||'未提供')"><i><b :style="{transform:'scaleX('+(percent||0)/100+')'}"></b></i>{{level||'—'}}</small>`
   }
 },
 mixins:[photos,remote,appearance],
 data:()=>({pageError:false,online:Device.cameraWifi(),settings:false,auto:Device.automatic(),confirmForget:false,ev:null,timer:null,ssid:Device.saved(),saved:Device.saved(),pass:'',mode:'remote',waiting:false,ready:false,busy:false,status:'',note:'',items:[],offset:0,total:0,lines:false,focus:false,locked:false,frame:'',op:''}),
 mounted(){
   window.receive=(key,a)=>{
     if(this.mode==='remote'&&this.cameraEvent?.(key,a)===true)return
     switch(key){
       case 'systemColors':
         this.look.system=readStyle().system;this.paintStyle();break
       case 'wallpaper':
         this.picking=false;this.wallError=a[1]
         if(a[0]){this.settings=true;this.tab='look';this.saveStyle({image:a[0],wall:true})}
         break
       case 'joining':
         this.settings=false;this.pass=this.note='';this.mode='remote'
         this.waiting=true;this.status='正在连接 α7 II…'
         break
       case 'usbAttached':
         if(!this.ready&&!this.waiting){
           this.home()
           if(this.wired)this.select(false,true)
         }
         break
       case 'nfc':
         if(!this.ready&&!this.waiting){this.home();this.select(true);if(this.settings)this.note='请先配置相机热点，保存后再碰一次'}
         break
       case 'status':this.status=a[0];break
       case 'fail':this.clearRemote();this.resetPhotos();this.refresh();this.waiting=this.ready=this.busy=false;this.note=a[0];break
       case 'ready':
         this.waiting=false;this.ready=true;this.pass='';this.saved=Device.saved();this.battery='';this.usb=a[3]==='usb'
         this.mode=a[1];this.initializing=!!a[2];this.total=a[0];if(this.mode==='card'&&this.total)this.act('page');break
       case 'ev':this.ev=a[0];break
       case 'timer':this.timer=a[0];break
       case 'caps':this.focus=a[0].includes('actHalfPressShutter');break
       case 'frame':break
       case 'detail':if(this.current?.[0]===a[0])this.detail=a[1];break
       case 'saved':this.savedFile=true;break
       case 'item':
         if(!this.items.length||a[0]>this.items[this.items.length-1][0])this.items.push(a)
         break
       case 'page':this.offset=a[0];break
       case 'note':this.note=a[0];break
       case 'done':
         this.busy=false
         if(this.op==='page')this.pageError=!!this.note
         this.completed();this.$nextTick(this.loadNearEnd)
         if(!this.usb&&!this.note&&this.op==='focus')this.locked=true
         if(this.op==='release'||this.op==='shoot')this.locked=false
     }
   }
   setInterval(()=>{if(!document.hidden&&this.ready&&this.mode==='remote'&&!this.busy&&!this.settingDial)Device.poll()},2400)
   this.refresh=()=>{this.online=Device.cameraWifi();this.wired=!!Device.usbPresent?.()}
   setInterval(()=>{if(!document.hidden&&!this.settings&&!this.ready&&!this.waiting)this.refresh()},3000)
   document.addEventListener('visibilitychange',this.refresh)
   window.addEventListener('focus',this.refresh)
   window.addEventListener('scroll',this.loadNearEnd,{passive:true})
   window.addEventListener('resize',()=>{this.menu=null;this.loadNearEnd()})
   window.goBack=()=>{
     if(this.menu){this.menu=null;return true}
     if(this.ready&&this.mode==='remote'&&this.cameraBack())return true
     if(this.batch||this.busy&&this.op!=='page')return true
     if(this.current){this.closePhoto();return true}
     if(this.selected.size){this.selected.clear();return true}
     if(this.settings)this.home()
     else if(this.ready||this.waiting)this.stop()
     else return false
     return true
   }
 },
 methods:{
   loadNearEnd(){
     if(this.batch||!this.ready||this.mode!=='card'||this.busy||this.pageError||this.offset>=this.total)return
     if(this.current){if(this.view>=this.items.length-2)this.act('page',this.offset);return}
     const remaining=document.documentElement.scrollHeight-window.innerHeight-window.scrollY
     if(remaining<=(window.scrollY>0?240:1))this.act('page',this.offset)
   },
   act(key,i=0){
     if(this.busy)return
     this.op=key;this.busy=true;this.note=''
     if(this.settingDial){this.afterDial={key,index:i};return}
     Device.action(key,i)
   },
   stop(){this.clearRemote();this.resetPhotos();Device.stop(false);this.pageError=false;this.timer=this.ev=null;this.waiting=this.ready=this.busy=this.locked=this.focus=false;this.note=this.frame='';this.offset=0;this.items=[]},
   home(){
     this.pass=this.note='';this.settings=this.confirmForget=false
     this.saved=this.ssid=Device.saved();this.auto=Device.automatic();this.refresh()
   },
   edit(tab='wifi'){this.home();this.tab=tab;this.settings=true},
   save(){
     this.note=Device.configure(this.ssid,this.pass,this.auto)
     if(!this.note)this.home()
   },
   select(nfc=false,attached=false){
     this.refresh()
     if(attached||!nfc&&(this.linkMode==='usb'||this.linkMode==='auto'&&this.wired)){
       this.stop();this.mode='remote';this.waiting=true;this.status='正在连接 USB 相机…'
       Device.joinUsb();return
     }
     if(!this.online&&!this.saved){this.edit();return}
     if(!this.online&&!this.auto){this.note='请先在系统 Wi-Fi 中连接相机，或在设置中开启自动连接';return}
     this.stop();this.mode='remote';this.waiting=true;this.status='正在连接 α7 II…'
     Device.join(this.saved,'','remote',this.online)
   },
   forget(){Device.forget();this.home()}
 }
}).mount('#app')





