const photos={
 data:()=>({columns:3,origin:'center',moving:false,pull:0,shift:0,selected:new Set(),view:-1,detail:null,plan:[],count:0,failed:[],result:'',batch:false,zoom:1,dx:0,dy:0}),
 computed:{
   pullProgress(){return Math.min(1,this.pull/Math.max(160,innerHeight*.42))},
   current(){return this.items[this.view]},
   visibleSlides(){return [this.view-1,this.view,this.view+1].filter(i=>this.items[i])},
   days(){
     const groups=[]
     this.items.forEach((item,index)=>{
       const date=item[3]||''
       let g=groups[groups.length-1]
       if(!g||g.date!==date){
         const [year,month,day]=date.split('-')
         g={date,label:date?year+'年'+Number(month)+'月'+Number(day)+'日':'日期未知',entries:[],start:index}
         groups.push(g)
       }
       g.entries.push({item,index})
     })
     return groups
   }
 },
 methods:{
   resetPhotos(){
     this.lift();this.closePhoto();this.selected.clear();this.plan=[];this.batch=false;this.result=''
   },
   tap(i){
     if(this.batch||Date.now()<this.ignoreUntil)return
     if(this.selected.size)this.toggle(i)
     else this.showPhoto(i)
   },
   toggleDay(day){
     if(this.batch)return
     const clear=day.entries.every(e=>this.selected.has(e.index))
     for(const e of day.entries)if(clear)this.selected.delete(e.index);else this.selected.add(e.index)
   },
   toggle(i){if(this.selected.has(i))this.selected.delete(i);else this.selected.add(i)},
   photoTransform(n){
     return n===this.view?{transform:'translate3d('+this.dx+'px,'+this.dy+'px,0) scale('+this.zoom+')'}:null
   },
   endMove(){this.swipe=null;this.shift=this.pull=0;this.moving=false},
   showPhoto(i){
     if(i<0||i>=this.items.length||this.batch)return
     if(this.view<0){
       const box=document.querySelector?.('[data-photo="'+i+'"]')?.getBoundingClientRect()
       this.origin=box?(box.left+box.width/2)+'px '+(box.top+box.height/2)+'px':'center'
       document.documentElement.style.overflow='hidden'
       Device.fullscreen(true)
     }
     this.lastTap=null;this.view=i;this.detail=null;this.result='';this.zoom=1;this.dx=this.dy=0
     Device.inspect(this.items[i][0])
     if(i>=this.items.length-2)this.loadNearEnd()
   },
   closePhoto(){
     if(this.view<0)return
     this.endMove();this.view=-1;this.detail=null;this.result=''
     Device.inspect(-1);Device.fullscreen(false)
     document.documentElement.style.overflow=''
     this.$nextTick(this.loadNearEnd)
   },
   // Coordinates are relative to the visible stage, not the scrolled gallery.
   bounds(e){
     const el=e.currentTarget,box=el.getBoundingClientRect()
     const img=el.querySelector('.activePhoto .loaded')||el.querySelector('.activePhoto img')
     const w=box.width||innerWidth,h=box.height||innerHeight
     const fit=img?.naturalWidth?Math.min(w/img.naturalWidth,h/img.naturalHeight):0
     return {cx:box.left+w/2,cy:box.top+h/2,w,h,
       iw:fit?img.naturalWidth*fit:w,ih:fit?img.naturalHeight*fit:h}
   },
   place(b,z,x,y){
     const mx=Math.max(0,(b.iw*z-b.w)/2),my=Math.max(0,(b.ih*z-b.h)/2)
     this.zoom=z
     this.dx=Math.max(-mx,Math.min(mx,x))
     this.dy=Math.max(-my,Math.min(my,y))
   },
   pair(touches,b){
     const [a,c]=touches
     return {x:(a.clientX+c.clientX)/2-b.cx,y:(a.clientY+c.clientY)/2-b.cy,
       span:Math.max(1,Math.hypot(c.clientX-a.clientX,c.clientY-a.clientY))}
   },
   swipeStart(e){
     const b=this.bounds(e),t=e.touches[0]
     const s={b,x:t.clientX,y:t.clientY,dx:this.dx,dy:this.dy,z:this.zoom,time:Date.now()}
     if(e.touches.length>=2){
       this.lastTap=null;this.shift=this.pull=0;this.moving=true
       s.pinch=this.pair(e.touches,b)
     }
     this.swipe=s
   },
   swipeMove(e){
     const s=this.swipe
     if(!s||!e.touches.length)return
     const t=e.touches[0],x=t.clientX-s.x,y=t.clientY-s.y
     if(s.pinch){
       if(e.touches.length<2)return
       const a=s.pinch,b=this.pair(e.touches,s.b)
       const z=Math.max(1,Math.min(6,s.z*b.span/a.span))
       this.place(s.b,z,b.x-(a.x-s.dx)*z/s.z,b.y-(a.y-s.dy)*z/s.z)
       return
     }
     if(!s.axis&&Math.hypot(x,y)<7)return
     this.moving=true
     if(s.z>1||s.afterPinch){
       this.place(s.b,s.z,s.dx+x,s.dy+y)
       return
     }
     if(!s.axis)s.axis=Math.abs(y)>Math.abs(x)?'y':'x'
     if(s.axis==='y'){
       if(!this.batch)this.pull=Math.max(0,y)
     }else{
       const edge=x>0?this.view===0:this.view===this.items.length-1
       this.shift=edge?x*.2:x
     }
   },
   swipeEnd(e){
     const s=this.swipe
     if(!s)return
     if(s.pinch||s.afterPinch){
       if(e.touches.length){
         this.swipeStart(e);this.swipe.afterPinch=true
       }else{
         this.endMove()
         if(this.zoom<1.035)this.place(s.b,1,0,0)
       }
       return
     }
     const t=e.changedTouches[0],x=t.clientX-s.x,y=t.clientY-s.y
     const elapsed=Math.max(1,Date.now()-s.time)
     const dismiss=s.axis==='y'&&s.z===1&&!this.batch&&
       (this.pull>=Math.min(145,s.b.h*.18)||(this.pull>55&&y/elapsed>.75))
     if(dismiss){this.closePhoto();return}
     this.endMove()
     if(!s.axis&&Math.hypot(x,y)<12&&elapsed<300){
       const prev=this.lastTap
       if(prev&&Date.now()-prev.time<320&&Math.hypot(prev.x-t.clientX,prev.y-t.clientY)<42){
         const z=this.zoom===1?2:1
         this.place(s.b,z,(s.b.cx-t.clientX)*(z-1),(s.b.cy-t.clientY)*(z-1))
         this.lastTap=null
       }else this.lastTap={x:t.clientX,y:t.clientY,time:Date.now()}
     }else if(s.z===1&&s.axis==='x'&&Math.abs(x)>50)this.showPhoto(this.view+(x<0?1:-1))
   },
   press(e,i){
     if(this.batch||e.touches.length!==1)return
     const t=e.touches[0]
     this.lift()
     const g=this.gesture={i,x:t.clientX,y:t.clientY}
     g.timer=setTimeout(()=>{
       g.active=true;g.before=new Set(this.selected);g.remove=g.before.has(i)
       this.range(i)
       g.scroll=setInterval(()=>{
         const speed=g.y<85?-10:g.y>innerHeight-64?10:0
         if(speed){window.scrollBy(0,speed);this.hit(g.x,g.y)}
       },30)
     },380)
   },
   range(i){
     const g=this.gesture
     if(!g||i===g.last)return
     g.last=i
     const next=new Set(g.before)
     for(let j=Math.min(i,g.i);j<=Math.max(i,g.i);j++){
       if(g.remove)next.delete(j);else next.add(j)
     }
     this.selected=next
   },
   hit(x,y){
     const el=document.elementFromPoint(x,y)?.closest('[data-photo]')
     if(el)this.range(Number(el.dataset.photo))
   },
   drag(e){
     const g=this.gesture;if(!g)return
     const t=e.touches[0]
     if(!g.active){if(Math.hypot(t.clientX-g.x,t.clientY-g.y)>9)this.lift();return}
     e.preventDefault();g.x=t.clientX;g.y=t.clientY;this.hit(g.x,g.y)
   },
   lift(e){
     const g=this.gesture;if(!g)return
     clearTimeout(g.timer);clearInterval(g.scroll)
     if(g.active){if(e?.cancelable)e.preventDefault();this.ignoreUntil=Date.now()+400}
     this.gesture=null
   },
   download(){
     if(this.batch)return
     this.plan=this.current?[this.view]:Array.from(this.selected).sort((a,b)=>a-b)
     if(!this.plan.length)return
     this.result='';this.count=0;this.failed=[];this.batch=true;this.nextFile()
   },
   nextFile(){
     if(!this.batch||this.busy)return
     if(this.count<this.plan.length){
       this.savedFile=false;this.act('save',this.items[this.plan[this.count]][0]);return
     }
     this.batch=false
     if(!this.current)this.selected=new Set(this.failed)
     this.result='已保存 '+(this.count-this.failed.length)+' 张'+(this.failed.length?'，失败 '+this.failed.length+' 张':'')
     clearTimeout(this.messageTimer)
     this.messageTimer=setTimeout(()=>this.result='',4000)
   },
   completed(){
     if(!this.batch)return
     if(this.op==='save'){
       if(!this.savedFile)this.failed.push(this.plan[this.count])
       this.count++
     }
     this.nextFile()
   }
 }
}
