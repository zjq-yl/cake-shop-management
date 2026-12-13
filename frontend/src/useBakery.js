import {ref, computed, watch, nextTick, onMounted, onBeforeUnmount} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import {api, allPages} from './api'
import {currentUser, currentRole, restoreSession, requireLogin, roleNames, signOut} from './auth'
import {editableVariants, availableVariants, startingPrice} from './product-options'

export const today=()=>{const d=new Date();return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
const statuses={PENDING_PAY:'待支付',PENDING_ACCEPT:'待接单',IN_PROGRESS:'制作中',READY_FOR_PICKUP:'待取货',COMPLETED:'已交付',CANCELLED:'已取消'}
const timeText=v=>(v||'').slice(0,5)
const asProduct=p=>({...p,price:Number(p.price||0),variants:p.variants.map(v=>({...v,size:v.name,price:Number(v.price)}))})
const asOrder=o=>({...o,pk:Number(o.id),id:o.orderNo,name:o.cakeName,productId:o.cakeId,price:Number(o.price),status:statuses[o.status]||o.status,statusCode:o.status,time:timeText(o.startTime),size:o.options?.find(v=>v.kind==='SIZE')?.name||'',code:o.pickupCode,created:new Date(o.createdAt).getTime()})
const asSlot=s=>({...s,open:s.enabled&&s.dayEnabled,time:`${timeText(s.startTime)} – ${timeText(s.endTime)}`})
const asNotice=n=>({...n,body:n.content,date:n.startAt?.slice(0,10)})
const paymentLabels={UNPAID:'未支付',PAID:'已支付',REFUNDED:'已退款'}
const empty=()=>({products:[],categories:[],categoryRows:[],orders:[],slots:[],accounts:[],notices:[],logs:[],handover:[],customer:{name:'',phone:''}})

export function useBakery(){
  const db=ref(empty()),role=currentRole,page=ref('home'),query=ref(''),category=ref('全部'),dateFilter=ref(''),statusFilter=ref('全部')
  const selected=ref(null),editing=ref(null),editType=ref(''),booking=ref(null),pickupId=ref(''),codes=ref(['','','','','','']),handoverNote=ref(''),checks=ref([]),chartEl=ref(null),newCategory=ref('')
  const uploadFiles=ref([]),uploadFile=ref(null),uploadPreview=ref(''),uploadError=ref(''),saving=ref(false),imageLoading=ref(false),loading=ref(false),loadError=ref(''),actionBusy=ref(false),summary=ref({}),salesDays=ref([]),passwordForm=ref({currentPassword:'',newPassword:''})
  const adminMenu=[['overview','经营概览','home'],['products','商品管理','cake'],['slots','预约时段','calendar'],['orders','订单管理','orders'],['accounts','账号管理','user'],['notices','公告管理','notice'],['sales','销售统计','chart'],['logs','操作日志','log']]
  const staffMenu=[['workbench','工作台','home'],['pending','待接单','orders'],['board','制作看板','chef'],['ready','待取货','bag'],['pickup','取货核销','scan'],['history','历史订单','log'],['handover','交班清单','check']]
  const customerMenu=[['home','首页'],['shop','蛋糕选购'],['mine','我的订单'],['announcements','门店公告'],['profile','个人中心']]
  const menu=computed(()=>role.value==='管理员'?adminMenu:role.value==='店员'?staffMenu:customerMenu)
  const productDetail=ref(null),productReviews=ref(null),galleryPhoto=ref('')
  const bookingDay=ref(null),copyDraft=ref(null),logDetail=ref(null),listPage=ref(1),productPage=ref(1)
  const quote=ref(null),quoteError=ref(''),quoteLoading=ref(false),payment=ref(null),reviewDraft=ref(null),transferDraft=ref(null),staffDirectory=ref([]),timeline=ref(null),timelineError=ref('')
  let generation=0,chart,refreshTimer,quoteGeneration=0
  function go(key){if(['mine','profile'].includes(key)&&!requireLogin())return;page.value=key;query.value='';dateFilter.value='';statusFilter.value='全部'}
  const img=p=>p?.image?.startsWith('/images/')&&import.meta.env.MODE==='demo'?import.meta.env.BASE_URL+p.image.slice(1):p?.image||''
  const used=s=>Number(s.usedCount||0)
  const rows=computed(()=>db.value.orders.filter(o=>(!dateFilter.value||o.date===dateFilter.value)&&(statusFilter.value==='全部'||o.status===statusFilter.value)&&(!query.value||(o.id+o.name+o.customer+o.phone).includes(query.value))))
  const dayOrders=computed(()=>db.value.orders.filter(o=>o.date===today()))
  const count=s=>dayOrders.value.filter(o=>o.status===s).length
  const revenue=computed(()=>Number(summary.value.salesAmount||0))
  const overdue=computed(()=>db.value.orders.filter(o=>o.status==='待取货'&&new Date(o.date+'T'+o.time)<new Date()))
  const upcoming=computed(()=>dayOrders.value.filter(o=>['待接单','制作中','待取货'].includes(o.status)).sort((a,b)=>a.time.localeCompare(b.time)))
  const orderRows=computed(()=>rows.value.filter(o=>page.value==='pending'?o.status==='待接单':page.value==='ready'?o.status==='待取货':page.value==='history'?['已交付','已取消'].includes(o.status):true))
  const products=computed(()=>db.value.products.filter(p=>(role.value==='管理员'||p.active)&&(category.value==='全部'||p.category===category.value)&&(p.name+' '+(p.tags||[]).join(' ')).includes(query.value)))
  const pagedOrders=computed(()=>orderRows.value.slice((listPage.value-1)*20,listPage.value*20))
  const pagedProducts=computed(()=>products.value.slice((productPage.value-1)*12,productPage.value*12))
  watch([page,query,category,dateFilter,statusFilter],()=>{listPage.value=1;productPage.value=1})
  const salesTotal=computed(()=>rows.value.filter(o=>o.status==='已交付').reduce((n,o)=>n+o.price,0))

  async function reload(){
    const epoch=++generation,admin=role.value==='管理员',staff=role.value==='店员',user=currentUser.value
    loading.value=true;loadError.value=''
    const firstDay=new Date();firstDay.setDate(firstDay.getDate()-6)
    const from=`${firstDay.getFullYear()}-${String(firstDay.getMonth()+1).padStart(2,'0')}-${String(firstDay.getDate()).padStart(2,'0')}`
    try{
      const [cakes,categories,orders,slots,accounts,notices,logs,handovers,stats,sales]=await Promise.all([
        allPages(admin?'/admin/cakes':'/cakes'),api(admin?'/admin/categories':'/categories'),
        user?allPages(admin?'/admin/workspace/orders':staff?'/staff/orders':'/orders'):[],
        api(admin?'/admin/slots':`/slots?date=${booking.value?.date||today()}`),
        admin?allPages('/admin/accounts'):[],api(admin?'/admin/notices':'/notices'),
        admin?allPages('/admin/logs'):[],staff?api('/staff/handovers'):[],
        admin?api('/admin/reports/summary'):{},admin?api(`/admin/reports/sales?from=${from}&to=${today()}`):[]
      ])
      if(epoch!==generation)return
      db.value={products:cakes.map(asProduct),categoryRows:categories,categories:categories.filter(c=>admin||c.enabled).map(c=>c.name),orders:orders.map(asOrder),slots:slots.map(asSlot),
        accounts:accounts.map(a=>({...a,name:a.nickname,active:a.enabled,role:roleNames[a.role]})),notices:notices.map(asNotice),
        logs:logs.map(l=>({...l,time:l.createdAt?.replace('T',' '),detail:`${l.module} / ${l.targetId||''} ${l.reason||''}`})),
        handover:handovers.map(h=>({...h,name:h.staff,time:h.createdAt?.replace('T',' ')})),customer:{name:user?.pickupName||user?.nickname||'',phone:user?.pickupPhone||user?.phone||''}}
      summary.value=stats;salesDays.value=sales
      if(selected.value){loadTimeline(selected.value).catch(()=>{});const updated=db.value.orders.find(o=>o.pk===selected.value.pk);if(updated)selected.value=updated}
    }catch(e){if(epoch===generation){loadError.value=e.message;throw e}}finally{if(epoch===generation)loading.value=false}
  }
  async function perform(operation){if(actionBusy.value)return;actionBusy.value=true;try{await operation();await reload()}catch(e){if(e!=='cancel'&&e!=='close'){ElMessage.error(e.message||'操作失败，请重试');if(e.status===409)await reload().catch(()=>{})}}finally{actionBusy.value=false}}
  watch(()=>currentUser.value?.id,()=>{generation++;db.value=empty();selected.value=null;editing.value=null;booking.value=null;payment.value=null;transferDraft.value=null;reviewDraft.value=null;page.value=role.value==='管理员'?'overview':role.value==='店员'?'workbench':'home';query.value='';category.value='全部';dateFilter.value='';statusFilter.value='全部';reload().catch(()=>{})})
  function clearUpload(){uploadFiles.value=[];if(uploadPreview.value)URL.revokeObjectURL(uploadPreview.value);uploadFile.value=null;uploadPreview.value='';uploadError.value=''}
  async function selectImage(event){const files=Array.from(event.target.files||[]);event.target.value='';if(!files.length)return;const draft=editing.value;clearUpload();if(files.length+(draft?.gallery?.length||0)>10){uploadError.value='每个商品最多10张图片，请先移除不需要的图片';return}if(files.some(f=>!['image/jpeg','image/png','image/webp'].includes(f.type)||f.size>10*1024*1024)){uploadError.value='请选择不超过10 MB的 JPG、PNG 或 WebP 图片';return}imageLoading.value=true;const url=URL.createObjectURL(files[0]);try{for(const file of files){const temp=URL.createObjectURL(file);try{const photo=new Image();photo.src=temp;await photo.decode()}finally{URL.revokeObjectURL(temp)}}if(editing.value!==draft){URL.revokeObjectURL(url);return}uploadFiles.value=files;uploadFile.value=files[0];uploadPreview.value=url}catch{URL.revokeObjectURL(url);uploadError.value='无法读取所选图片'}finally{imageLoading.value=false}}
  watch(editing,value=>{if(!value)clearUpload()})
  async function openEdit(type,item){clearUpload();editType.value=type;editing.value=item?JSON.parse(JSON.stringify(item)):type==='products'?{name:'',category:db.value.categories[0],price:168,image:'',description:'',active:true,sortNo:0}:type==='slots'?{date:dateFilter.value||today(),time:'17:00 – 18:00',capacity:20,open:true}:type==='accounts'?{name:'',phone:'',role:'店员',active:true}:{title:'',body:'',published:false,pinned:false,startAt:today()+'T00:00',endAt:(Number(today().slice(0,4))+1)+today().slice(4)+'T23:59'};if(type==='categories')editing.value=item?JSON.parse(JSON.stringify(item)):{name:'',enabled:true,sortNo:0};if(type==='products'){editing.value.variants=editableVariants(editing.value);editing.value.options||=[];editing.value.gallery=[];editing.value.removedImages=[];if(item?.id){const draft=editing.value;try{const gallery=await api(`/admin/cakes/${item.id}/images`);if(editing.value===draft)draft.gallery=gallery}catch(e){uploadError.value=e.message}}}}
  const slotBody=x=>({date:x.date,startTime:x.time.split(/[–—-]/)[0]?.trim(),endTime:x.time.split(/[–—-]/)[1]?.trim(),capacity:x.capacity,enabled:x.open})
  const noticeBody=x=>({title:x.title,content:x.body,published:x.published,pinned:!!x.pinned,startAt:x.startAt,endAt:x.endAt})
  async function saveEdit(){
    if(saving.value||imageLoading.value)return
    const x=editing.value,t=editType.value;if(!x)return
    saving.value=true
    try{
      if(t==='products'){
        const enabled=x.variants.filter(v=>v.enabled)
        if(!x.name.trim()||!enabled.length||enabled.some(v=>!Number.isFinite(Number(v.price))||Number(v.price)<=0)||(!x.image&&!uploadFile.value))throw new Error('请填写商品名称、图片和至少一个有效的尺寸价格')
        const cat=db.value.categoryRows.find(c=>c.name===x.category);if(!cat)throw new Error('请选择分类')
        const body={name:x.name,categoryId:cat.id,description:x.description,tags:(x.tags||[]).join(','),sortNo:x.sortNo||0,active:false}
        const saved=await api('/admin/cakes'+(x.id?'/'+x.id:''),{method:x.id?'PUT':'POST',body});x.id=saved.id
        await api(`/admin/cakes/${x.id}/options`,{method:'PUT',body:{options:[...x.variants.map((v,i)=>({kind:'SIZE',name:v.size,price:Number(v.price)||0,enabled:v.enabled,sortNo:i})),...(x.options||[]).filter(v=>v.kind!=='SIZE')]}})
        for(const id of x.removedImages||[])await api(`/admin/cakes/${x.id}/images/${id}`,{method:'DELETE'});x.removedImages=[];
        if(uploadFiles.value.length){const files=[...uploadFiles.value];for(let i=0;i<files.length;i++){const data=new FormData();data.append('file',files[i]);const uploaded=await api(`/admin/cakes/${x.id}/images`,{method:'POST',body:data});x.gallery.push(uploaded);if(i===0)x.image=uploaded.url;uploadFiles.value=uploadFiles.value.filter(f=>f!==files[i])}clearUpload()}
        if(x.gallery?.length)await api(`/admin/cakes/${x.id}/images/order`,{method:'PUT',body:{ids:x.gallery.map(v=>v.id)}})
        await api(`/admin/cakes/${x.id}/cover`,{method:'PUT',body:{url:x.image}})
        await api(`/admin/cakes/${x.id}/status`,{method:'PATCH',body:{enabled:x.active}})
      }else if(t==='categories')await api('/admin/categories'+(x.id?'/'+x.id:''),{method:x.id?'PUT':'POST',body:x})
      else if(t==='slots')await api('/admin/slots'+(x.id?'/'+x.id:''),{method:x.id?'PUT':'POST',body:slotBody(x)})
      else if(t==='notices')await api('/admin/notices'+(x.id?'/'+x.id:''),{method:x.id?'PUT':'POST',body:noticeBody(x)})
      else if(t==='accounts'){
        const result=await api('/admin/accounts'+(x.id?'/'+x.id:''),{method:x.id?'PUT':'POST',body:{nickname:x.name,phone:x.phone,enabled:x.active}})
        if(result.temporaryPassword)await ElMessageBox.alert(`账号：${x.phone}\n初始密码：${result.temporaryPassword}\n请记录并交给该店员，登录后可修改密码。`,'店员账号已创建',{confirmButtonText:'已记录'})
      }
      editing.value=null;await reload();ElMessage.success('已保存')
    }catch(e){ElMessage.error(e.message||'保存失败')}finally{saving.value=false}
  }
  const remove=(type,item)=>perform(async()=>{await ElMessageBox.confirm('确定删除这条记录吗？','删除确认',{type:'warning'});await api(`/admin/${type==='products'?'cakes':type}/${item.id}`,{method:'DELETE'});ElMessage.success('已删除')})
  const toggle=(type,item,key)=>perform(async()=>{
    if(type==='products')await api(`/admin/cakes/${item.id}/status`,{method:'PATCH',body:{enabled:!item.active}})
    else if(type==='categories')await api(`/admin/categories/${item.id}`,{method:'PUT',body:{...item,enabled:!item.enabled}})
    else if(type==='slots')await api(`/admin/slots/${item.id}`,{method:'PUT',body:slotBody({...item,open:!item.open})})
    else if(type==='accounts'){const {value}=await ElMessageBox.prompt('请输入启停原因','账号状态',{inputValidator:v=>!!v?.trim()||'请填写原因'});await api(`/admin/accounts/${item.id}/status`,{method:'PATCH',body:{enabled:!item.active,reason:value}})}
    else if(type==='notices')await api(`/admin/notices/${item.id}`,{method:'PUT',body:noticeBody({...item,published:!item.published})})
    ElMessage.success('状态已更新')
  })
  const addCategory=()=>perform(async()=>{const name=newCategory.value.trim();if(!name)throw new Error('请输入分类名称');await api('/admin/categories',{method:'POST',body:{name,sortNo:db.value.categories.length,enabled:true}});newCategory.value=''})
  watch([page,dateFilter],async()=>{if(page.value!=='slots')return;try{bookingDay.value=await api(`/admin/booking-days/${dateFilter.value||today()}`)}catch(e){ElMessage.error(e.message)}})
  const toggleDay=()=>perform(async()=>{const date=dateFilter.value||today();await ElMessageBox.confirm(`确认${bookingDay.value?.enabled?'关闭':'开放'} ${date} 的所有预约？已有订单会保留。`,'整日预约');bookingDay.value=await api(`/admin/booking-days/${date}/status`,{method:'PUT',body:{enabled:!bookingDay.value?.enabled}})})
  const copySlots=()=>perform(async()=>{const draft=copyDraft.value;if(!draft.target)throw new Error('请选择目标日期');const targets=Array.from({length:draft.days},(_,i)=>{const d=new Date(draft.target+'T12:00');d.setDate(d.getDate()+i);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`});await api('/admin/slots/copy',{method:'POST',body:{source:draft.source,targets}});copyDraft.value=null;ElMessage.success('时段已复制')})
  async function openProduct(p){try{const detail=asProduct(await api('/cakes/'+p.id));productDetail.value=detail;galleryPhoto.value=detail.image;productReviews.value=null;const reviews=await api(`/cakes/${p.id}/reviews`);if(productDetail.value?.id===p.id)productReviews.value=reviews}catch(e){ElMessage.error(e.message)}}
  async function moreReviews(){const p=productDetail.value,r=productReviews.value;if(!p||!r)return;try{const next=await api(`/cakes/${p.id}/reviews?page=${r.page+1}`);productReviews.value={...next,items:[...r.items,...next.items]}}catch(e){ElMessage.error(e.message)}}
  async function startBooking(p){if(!requireLogin())return;productDetail.value=null;if(currentUser.value.role!=='CUSTOMER'){ElMessage.warning('请使用顾客账号预约');return}const variants=availableVariants(p);if(!variants.length)return;booking.value={productId:p.id,name:p.name,image:p.image,size:variants[0].size,customer:db.value.customer.name,phone:db.value.customer.phone,date:today(),slotId:null,note:'',greeting:'',requestNo:crypto.randomUUID(),flavor:p.options?.find(v=>v.kind==='FLAVOR'&&v.enabled)?.id||null,extras:[]};await loadSlots()}
  const bookingVariants=computed(()=>db.value.products.find(p=>p.id===booking.value?.productId)?.variants.filter(v=>v.enabled)||[])
  const bookingOptions=computed(()=>db.value.products.find(p=>p.id===booking.value?.productId)?.options.filter(v=>v.enabled&&v.kind!=='SIZE')||[])
  const bookingTotal=computed(()=>Number(quote.value?.amount||0))
  const quoteBody=()=>({cakeId:booking.value.productId,sizeOptionId:bookingVariants.value.find(v=>v.size===booking.value.size)?.id,optionIds:[...(booking.value.flavor?[booking.value.flavor]:[]),...booking.value.extras]})
  async function refreshQuote(){const epoch=++quoteGeneration;quote.value=null;quoteError.value='';if(!booking.value)return;quoteLoading.value=true;try{const result=await api('/orders/quote',{method:'POST',body:quoteBody()});if(epoch===quoteGeneration)quote.value=result}catch(e){if(epoch===quoteGeneration)quoteError.value=e.message}finally{if(epoch===quoteGeneration)quoteLoading.value=false}}
  watch(()=>booking.value?[booking.value.productId,booking.value.size,booking.value.flavor,...booking.value.extras]:null,()=>{if(booking.value)booking.value.requestNo=crypto.randomUUID();refreshQuote()})
  const availableSlots=computed(()=>db.value.slots.filter(s=>s.date===booking.value?.date&&s.open&&new Date(s.date+'T'+s.startTime)>new Date()))
  async function loadSlots(){const date=booking.value?.date;if(!date)return;try{const slots=await api('/slots?date='+date);if(booking.value?.date===date)db.value.slots=slots.map(asSlot)}catch(e){ElMessage.error(e.message)}}
  watch(()=>booking.value?.date,()=>{if(booking.value){booking.value.slotId=null;loadSlots()}})
  const submitBooking=()=>perform(async()=>{
    const b=booking.value;if(!b||!quote.value||quoteLoading.value)return
    if(!b.customer.trim()||!/^1\d{10}$/.test(b.phone))throw new Error('请填写取货人和11位手机号')
    if(!b.slotId)throw new Error('请选择预约时段')
    try{const order=await api('/orders',{method:'POST',body:{...quoteBody(),quoteHash:quote.value.hash,requestNo:b.requestNo,slotId:b.slotId,contact:b.customer,phone:b.phone,greeting:b.greeting,note:b.note}});booking.value=null;page.value='mine';openPayment(asOrder(order))}
    catch(e){if(e.status===409){b.requestNo=crypto.randomUUID();await refreshQuote();await loadSlots()}throw e}
  })
  function openPayment(o){payment.value={...o,requestNo:crypto.randomUUID(),attempt:null}}
  const payOrder=success=>perform(async()=>{const p=payment.value;if(!p)return;if(p.attempt!==success){p.requestNo=crypto.randomUUID();p.attempt=success}
    const result=asOrder(await api(`/orders/${p.pk}/pay`,{method:'POST',body:{requestNo:p.requestNo,success}}))
    if(result.status==='待接单'){payment.value=null;ElMessage.success('支付成功，等待门店接单')}
    else if(result.status==='已取消'){payment.value=null;ElMessage.warning('支付超时，名额已释放')}
    else{payment.value={...result,requestNo:crypto.randomUUID(),attempt:null};ElMessage.warning('本次模拟支付失败，可重新支付')}
  })
  async function loadTimeline(o){timeline.value=null;timelineError.value='';try{const prefix=role.value==='管理员'?'/admin/workspace/orders':role.value==='店员'?'/staff/orders':'/orders';const data=await api(`${prefix}/${o.pk}/timeline`);if(selected.value?.pk===o.pk)timeline.value=data}catch(e){timelineError.value=e.message}}
  function openOrder(o){selected.value=o;loadTimeline(o)}
  const reviewOrder=()=>perform(async()=>{const r=reviewDraft.value;await api(`/orders/${r.pk}/review`,{method:'POST',body:{score:r.score,content:r.content}});reviewDraft.value=null;ElMessage.success('感谢你的评价')})
  const rejectOrder=o=>perform(async()=>{const {value}=await ElMessageBox.prompt('请说明无法接单的原因，支付金额将退回','拒绝接单',{inputValidator:v=>!!v?.trim()||'请填写原因'});await api(`/staff/orders/${o.pk}/reject`,{method:'POST',body:{reason:value}})})
  const noteOrder=o=>perform(async()=>{const {value}=await ElMessageBox.prompt('补充订单跟进记录（顾客可见）','订单备注',{inputValidator:v=>!!v?.trim()||'请填写内容'});await api(`/staff/orders/${o.pk}/notes`,{method:'POST',body:{reason:value}})})
  async function openTransfer(o){try{staffDirectory.value=await api('/staff/directory');transferDraft.value={pk:o.pk,staffId:null,reason:''}}catch(e){ElMessage.error(e.message)}}
  const transferOrder=()=>perform(async()=>{const t=transferDraft.value;if(!t.staffId||!t.reason.trim())throw new Error('请选择店员并说明转交原因');await api(`/staff/orders/${t.pk}/transfer`,{method:'POST',body:t});transferDraft.value=null;ElMessage.success('已转交制作')})
  const transition=(o,status)=>perform(async()=>{if(status==='已取消'){const {value}=await ElMessageBox.prompt('请填写取消原因','取消预约',{inputValidator:v=>!!v?.trim()||'请填写原因'});await api(`/orders/${o.pk}/cancel`,{method:'POST',body:{reason:value}})}else{await ElMessageBox.confirm(status==='制作中'?'确认接单并开始制作？顾客将无法自助取消。':'确认蛋糕已制作完成？','确认操作');await api(`/staff/orders/${o.pk}/${status==='制作中'?'accept':'ready'}`,{method:'POST'})}ElMessage.success('订单状态已更新')})
  function codeInput(i,e){codes.value[i]=e.target.value.replace(/\D/g,'').slice(-1);if(codes.value[i]&&i<5)e.target.nextElementSibling?.focus()}
  function pasteCode(e){e.preventDefault();const value=e.clipboardData.getData('text').replace(/\D/g,'').slice(0,6);codes.value=Array.from({length:6},(_,i)=>value[i]||'')}
  function pickup(o){pickupId.value=o.id;codes.value=['','','','','',''];page.value='pickup'}
  const verify=()=>perform(async()=>{if(codes.value.join('').length!==6)throw new Error('请输入六位取货码');const body={orderNo:pickupId.value.trim(),code:codes.value.join('')};const order=await api('/staff/pickup/check',{method:'POST',body});await ElMessageBox.confirm(`${order.cakeName} · ${order.customer} · ${order.phone}，确认已交付蛋糕？`,'取货码校验通过',{confirmButtonText:'确认交付',cancelButtonText:'暂不交付'});await api('/staff/pickup/confirm',{method:'POST',body});pickupId.value='';codes.value=['','','','','',''];ElMessage.success('取货核销成功')})
  const handover=()=>perform(async()=>{if(checks.value.length!==3)throw new Error('请完成三项交班检查');await api('/staff/handovers',{method:'POST',body:{note:handoverNote.value,checks:checks.value}});checks.value=[];handoverNote.value='';ElMessage.success('交班记录已保存')})
  const saveProfile=()=>perform(async()=>{const profile=db.value.customer;currentUser.value=await api('/me',{method:'PATCH',body:{nickname:profile.name,pickupName:profile.name,pickupPhone:profile.phone}});ElMessage.success('资料已保存')})
  const changePassword=()=>perform(async()=>{await api('/auth/password',{method:'POST',body:passwordForm.value});passwordForm.value={currentPassword:'',newPassword:''};currentUser.value=null;ElMessage.success('密码已修改，请重新登录')})
  function exportCsv(){const data=[['订单号','蛋糕','日期','金额','状态'],...rows.value.map(o=>[o.id,o.name,o.date,o.price,o.status])].map(r=>r.map(v=>'"'+String(v).replace(/^[=+@-]/,"'$&").replaceAll('"','""')+'"').join(',')).join('\r\n');const url=URL.createObjectURL(new Blob(['\ufeff'+data],{type:'text/csv;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download='莓朵销售订单.csv';a.click();URL.revokeObjectURL(url)}
  async function draw(){await nextTick();if(!chartEl.value){chart?.dispose();chart=null;return}if(chart&&chart.getDom()!==chartEl.value){chart.dispose();chart=null}const echarts=await import('./charts');if(!chartEl.value)return;chart ||= echarts.init(chartEl.value);const days=Array.from({length:7},(_,i)=>{const d=new Date();d.setDate(d.getDate()-6+i);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`});chart.setOption({grid:{left:62,right:28,top:35,bottom:40},tooltip:{trigger:'axis'},xAxis:{type:'category',data:days.map(d=>d.slice(5))},yAxis:{type:'value',axisLabel:{formatter:'¥{value}'}},series:[{type:'line',smooth:true,data:days.map(d=>Number(salesDays.value.find(s=>s.date===d)?.salesAmount||0)),lineStyle:{color:'#dc7992'},areaStyle:{color:'#f4c7d2',opacity:.45}}]});chart.resize()}
  watch([page,salesDays],draw,{flush:'post'})
  onMounted(async()=>{try{await restoreSession();await reload()}catch(e){loadError.value=e.message}window.addEventListener('resize',draw);refreshTimer=setInterval(()=>{if(!editing.value&&!booking.value&&!actionBusy.value&&!document.hidden)reload().catch(()=>{})},30000)})
  onBeforeUnmount(()=>{generation++;clearInterval(refreshTimer);clearUpload();chart?.dispose();window.removeEventListener('resize',draw)})
  return {uploadFiles,productDetail,productReviews,galleryPhoto,openProduct,moreReviews,bookingDay,copyDraft,toggleDay,copySlots,logDetail,listPage,productPage,pagedOrders,pagedProducts,quote,quoteError,quoteLoading,bookingOptions,payment,paymentLabels,openPayment,payOrder,reviewDraft,reviewOrder,transferDraft,staffDirectory,openTransfer,transferOrder,timeline,timelineError,openOrder,rejectOrder,noteOrder,db,role,page,query,category,dateFilter,statusFilter,selected,editing,editType,booking,pickupId,codes,handoverNote,checks,chartEl,newCategory,uploadFile,uploadPreview,uploadError,saving,imageLoading,loading,loadError,actionBusy,summary,passwordForm,adminMenu,staffMenu,customerMenu,menu,go,img,used,rows,dayOrders,count,revenue,overdue,upcoming,orderRows,products,salesTotal,reload,clearUpload,selectImage,openEdit,saveEdit,remove,toggle,addCategory,startBooking,bookingVariants,bookingTotal,availableSlots,submitBooking,transition,codeInput,pasteCode,pickup,verify,handover,saveProfile,changePassword,exportCsv,today,availableVariants,startingPrice}
}
