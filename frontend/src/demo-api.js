import catalog from '../static-demo/catalog.json'

const prefix=import.meta.env.BASE_URL
const storageKey='meiduo-static-demo-v1'
const sessionKey='meiduo-static-demo-user'
const now=()=>new Date().toISOString().slice(0,19)
const localDate=(offset=0)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
const stamp=()=>Date.now()+Math.floor(Math.random()*1000)
const asset=url=>url?.startsWith('/images/')?prefix+url.slice(1):url
const initial=()=>{
  const names=['水果蛋糕','巧克力','慕斯蛋糕','奶油蛋糕']
  const categories=names.map((name,i)=>({id:i+1,name,sortNo:(i+1)*10,enabled:true}))
  const cakes=catalog.map((p,i)=>({...p,categoryId:categories.find(c=>c.name===p.category)?.id||1,
    image:asset(p.image),images:[asset(p.image)],sortNo:i,active:true,tags:[],
    variants:p.sizes.map((v,j)=>({id:p.id*10+j+1,kind:'SIZE',name:v.name,price:v.price,enabled:true,sortNo:j})),
    options:p.sizes.map((v,j)=>({id:p.id*10+j+1,kind:'SIZE',name:v.name,price:v.price,enabled:true,sortNo:j})),price:p.sizes[0]?.price||0}))
  const day=localDate(1)
  const examples=['PENDING_ACCEPT','IN_PROGRESS','READY_FOR_PICKUP','COMPLETED'].map((status,i)=>({
    id:String(100+i),orderNo:'DEMO2026'+String(100+i),customerId:3,cakeId:cakes[i].id,cakeName:cakes[i].name,
    image:cakes[i].image,categoryId:cakes[i].categoryId,slotId:i%3+1,price:cakes[i].price,
    status,payStatus:'PAID',date:day,startTime:['10:00','14:00','17:00'][i%3],endTime:['11:00','15:00','18:00'][i%3],
    customer:'演示顾客',phone:'13800000003',greeting:'生日快乐',note:'静态演示订单',options:[{optionId:cakes[i].variants[0].id,kind:'SIZE',name:cakes[i].variants[0].name,price:cakes[i].price}],
    createdAt:now(),maker:i===1?'演示店员':null,makerId:i===1?2:null,
    completedAt:i===3?now():null,code:i===2?'123456':null,reviewed:false,
    events:[{id:1000+i,action:'BOOKED',remark:'演示预约已创建',fromStatus:null,toStatus:status,createdAt:now(),actor:'演示顾客'}],payments:[]
  }))
  return {categories,cakes,orders:examples,slots:[['10:00','11:00'],['14:00','15:00'],['17:00','18:00']].map(([startTime,endTime],i)=>({id:i+1,date:day,startTime,endTime,capacity:20,usedCount:[2,1,1][i],enabled:true,dayEnabled:true})),
    accounts:[{id:1,phone:'13800000001',nickname:'演示管理员',role:'ADMIN',enabled:true},{id:2,phone:'13800000002',nickname:'演示店员',role:'STAFF',enabled:true},{id:3,phone:'13800000003',nickname:'演示顾客',role:'CUSTOMER',enabled:true}],
    notices:[{id:1,title:'欢迎来到莓朵',content:'这是静态演示网站。可以切换顾客、店员和管理员，体验预约与管理流程。这里的操作只保存在当前浏览器。',startAt:now(),endAt:localDate(365)+'T23:59:59',pinned:true,published:true,updatedAt:now()}],
    logs:[],handovers:[],days:{}}
}
let state
try{state=JSON.parse(localStorage.getItem(storageKey))||initial()}catch{state=initial()}
let session
try{session=JSON.parse(sessionStorage.getItem(sessionKey))}catch{}
const save=()=>localStorage.setItem(storageKey,JSON.stringify(state))
const saveSession=()=>sessionStorage.setItem(sessionKey,JSON.stringify(session))
const paginate=(items,url)=>{const page=Math.max(0,Number(url.searchParams.get('page')||0)),size=Math.max(1,Number(url.searchParams.get('size')||20));return {items:items.slice(page*size,(page+1)*size),total:items.length,page,size}}
const fail=(message,status=400)=>{const error=new Error(message);error.status=status;throw error}
const find=(items,id)=>items.find(x=>x.id===Number(id))||fail('演示记录不存在',404)
const actor=()=>session?.nickname||'演示用户'
const log=(module,action,targetId,beforeData=null,afterData=null,reason='')=>{state.logs.unshift({id:stamp(),actor:actor(),module,action,targetId,beforeData:beforeData?JSON.stringify(beforeData):null,afterData:afterData?JSON.stringify(afterData):null,result:'SUCCESS',reason,createdAt:now()})}
const publicNotices=()=>state.notices.filter(n=>n.published&&n.startAt<=now()&&n.endAt>now()).sort((a,b)=>Number(b.pinned)-Number(a.pinned))
const event=(order,action,remark,toStatus=order.status)=>{order.events||=[];order.events.push({id:stamp(),action,remark,fromStatus:order.status,toStatus,createdAt:now(),actor:actor()});order.status=toStatus}
const orderView=(o,role)=>({...o,pickupCode:role==='CUSTOMER'&&o.status==='READY_FOR_PICKUP'?o.code:null,code:undefined,events:undefined,payments:undefined})
const pageOrders=(url,role)=>paginate((role==='CUSTOMER'?state.orders.filter(o=>o.customerId===session?.id):state.orders).slice().reverse().map(o=>orderView(o,role)),url)
const idFrom=(path,index)=>Number(path.split('/')[index])

export async function demoApi(path,{method='GET',body}={}){
  const url=new URL(path,'https://demo.invalid')
  const p=url.pathname
  const write=method!=='GET'
  if(p==='/auth/demo-login'&&method==='POST'){
    session=state.accounts.find(a=>a.role===body.role&&a.enabled)||fail('演示账号不可用')
    saveSession();return {...session,pickupName:session.nickname,pickupPhone:session.phone}
  }
  if(p==='/auth/register'&&method==='POST'){
    if(state.accounts.some(a=>a.phone===body.phone))fail('手机号已存在')
    session={id:stamp(),phone:body.phone,nickname:body.nickname,role:'CUSTOMER',enabled:true};state.accounts.push(session);saveSession();save();return session
  }
  if(p==='/auth/login'&&method==='POST'){
    session=state.accounts.find(a=>a.phone===body.phone&&a.enabled)||fail('演示账号不存在，请使用下方角色入口')
    saveSession();return session
  }
  if(p==='/auth/logout'){session=null;sessionStorage.removeItem(sessionKey);return null}
  if(p==='/auth/password'){session=null;sessionStorage.removeItem(sessionKey);return null}
  if(p==='/me'){
    if(!session)fail('请先登录',401)
    if(write){Object.assign(session,{nickname:body.nickname,pickupName:body.pickupName,pickupPhone:body.pickupPhone});const user=find(state.accounts,session.id);Object.assign(user,session);saveSession();save()}
    return session
  }
  if(method==='GET'&&(p==='/categories'||p==='/admin/categories'))return p.startsWith('/admin')?state.categories:state.categories.filter(c=>c.enabled)
  if(p.startsWith('/admin/categories/')){
    const id=idFrom(p,3),old=find(state.categories,id)
    if(method==='DELETE')state.categories=state.categories.filter(c=>c.id!==id)
    else Object.assign(old,body)
    log('categories',method,id,old,body);save();return old
  }
  if(p==='/admin/categories'&&method==='POST'){
    const item={id:stamp(),...body};state.categories.push(item);log('categories','CREATE',item.id,null,item);save();return item
  }
  if(method==='GET'&&(p==='/cakes'||p==='/admin/cakes')){
    const list=state.cakes.filter(c=>p.startsWith('/admin')||c.active)
    return paginate(list,url)
  }
  if(/^\/cakes\/\d+$/.test(p))return find(state.cakes,idFrom(p,2))
  if(/^\/cakes\/\d+\/reviews$/.test(p)){
    const id=idFrom(p,2),items=state.orders.filter(o=>o.cakeId===id&&o.review).map(o=>({id:o.id,score:o.review.score,content:o.review.content,createdAt:o.review.createdAt,customer:'演示顾客'}))
    return {...paginate(items,url),average:items.length?items.reduce((n,r)=>n+r.score,0)/items.length:0}
  }
  if(p==='/admin/cakes'&&method==='POST'){
    const cat=find(state.categories,body.categoryId),cake={id:stamp(),...body,category:cat.name,image:'',images:[],variants:[],options:[],price:0}
    state.cakes.push(cake);log('cakes','CREATE',cake.id,null,cake);save();return cake
  }
  if(/^\/admin\/cakes\/\d+/.test(p)){
    const id=idFrom(p,3),cake=find(state.cakes,id),tail=p.split('/').slice(4).join('/')
    if(!tail){if(method==='DELETE'){state.cakes=state.cakes.filter(c=>c.id!==id);log('cakes','DELETE',id,cake);save();return null}Object.assign(cake,body,{category:find(state.categories,body.categoryId).name});log('cakes','UPDATE',id,null,body)}
    else if(tail==='status'){cake.active=body.enabled;log('cakes','STATUS',id,null,{active:cake.active})}
    else if(tail==='options'){cake.options=body.options.map((o,i)=>({...o,id:cake.options.find(x=>x.kind===o.kind&&x.name===o.name)?.id||stamp()+i}));cake.variants=cake.options.filter(o=>o.kind==='SIZE');cake.price=Math.min(...cake.variants.filter(v=>v.enabled).map(v=>v.price));log('cake-options','REPLACE',id,null,cake.options);save();return cake.options}
    else if(tail==='images'&&method==='GET')return cake.images.map((url,i)=>({id:i+1,url,sortNo:i}))
    else if(tail==='images'&&method==='POST'){
      const file=body.get('file');const data=await new Promise((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(reader.result);reader.onerror=reject;reader.readAsDataURL(file)})
      cake.images.push(data);cake.image=data;log('cake-images','UPLOAD',id);save();return {id:cake.images.length,url:data,sortNo:cake.images.length-1}
    }
    else if(tail==='images/order'){cake.images=body.ids.map(i=>cake.images[i-1]).filter(Boolean);cake.image=cake.images[0];log('cake-images','SORT',id)}
    else if(tail==='cover'){cake.image=body.url;log('cakes','COVER',id)}
    else if(tail.startsWith('images/')&&method==='DELETE'){cake.images.splice(Number(tail.split('/')[1])-1,1);cake.image=cake.images[0]||'';log('cake-images','DELETE',id)}
    save();return cake
  }
  if(method==='GET'&&(p==='/slots'||p==='/admin/slots')){
    const date=url.searchParams.get('date');return state.slots.filter(s=>(!date||s.date===date)&&(p.startsWith('/admin')||s.enabled&&s.dayEnabled))
  }
  if(p==='/admin/slots'&&method==='POST'){
    const slot={id:stamp(),...body,usedCount:0,dayEnabled:state.days[body.date]!==false};state.slots.push(slot);log('slots','CREATE',slot.id);save();return slot
  }
  if(/^\/admin\/slots\/\d+$/.test(p)){
    const id=idFrom(p,3),slot=find(state.slots,id)
    if(method==='DELETE')state.slots=state.slots.filter(s=>s.id!==id);else Object.assign(slot,body)
    log('slots',method,id);save();return slot
  }
  if(p==='/admin/slots/copy'){
    const source=state.slots.filter(s=>s.date===body.source),result=[]
    for(const date of body.targets)for(const slot of source){const copied={...slot,id:stamp()+result.length,date,usedCount:0};state.slots.push(copied);result.push(copied)}
    log('slots','COPY',null);save();return result
  }
  if(p.startsWith('/admin/booking-days/')){
    const date=p.split('/')[3]
    if(write){state.days[date]=body.enabled;state.slots.filter(s=>s.date===date).forEach(s=>s.dayEnabled=body.enabled);save()}
    return {date,enabled:state.days[date]!==false}
  }
  if(method==='GET'&&(p==='/notices'||p==='/admin/notices'))return p.startsWith('/admin')?state.notices:publicNotices()
  if(p==='/admin/notices'&&method==='POST'){
    const item={id:stamp(),...body,updatedAt:now()};state.notices.unshift(item);log('notices','CREATE',item.id);save();return item
  }
  if(/^\/admin\/notices\/\d+$/.test(p)){
    const id=idFrom(p,3),item=find(state.notices,id)
    if(method==='DELETE')state.notices=state.notices.filter(n=>n.id!==id);else Object.assign(item,body,{updatedAt:now()})
    log('notices',method,id);save();return item
  }
  if(p==='/admin/accounts'){
    if(method==='GET')return paginate(state.accounts,url)
    const item={id:stamp(),phone:body.phone,nickname:body.nickname,role:'STAFF',enabled:body.enabled};state.accounts.push(item);log('accounts','CREATE_STAFF',item.id);save();return {account:item,temporaryPassword:'演示模式无需密码'}
  }
  if(/^\/admin\/accounts\/\d+/.test(p)){
    const id=idFrom(p,3),item=find(state.accounts,id)
    if(p.endsWith('/status'))item.enabled=body.enabled;else Object.assign(item,body)
    log('accounts',method,id);save();return item
  }
  if(p==='/orders/quote'){
    const cake=find(state.cakes,body.cakeId),ids=[body.sizeOptionId,...(body.optionIds||[])],options=ids.map(id=>cake.options.find(o=>o.id===id&&o.enabled)||fail('所选规格不可用'))
    return {amount:options.reduce((n,o)=>n+Number(o.price),0),hash:'static-demo-quote',options:options.map(o=>({optionId:o.id,kind:o.kind,name:o.name,price:o.price}))}
  }
  if(p==='/orders'&&method==='POST'){
    const cake=find(state.cakes,body.cakeId),slot=find(state.slots,body.slotId),options=[body.sizeOptionId,...(body.optionIds||[])].map(id=>find(cake.options,id))
    const id=stamp(),order={id:String(id),orderNo:'DEMO'+id,customerId:session.id,cakeId:cake.id,cakeName:cake.name,image:cake.image,categoryId:cake.categoryId,slotId:slot.id,price:options.reduce((n,o)=>n+Number(o.price),0),status:'PENDING_PAY',payStatus:'UNPAID',date:slot.date,startTime:slot.startTime,endTime:slot.endTime,customer:body.contact,phone:body.phone,greeting:body.greeting,note:body.note,options:options.map(o=>({optionId:o.id,kind:o.kind,name:o.name,price:o.price})),createdAt:now(),expiresAt:new Date(Date.now()+15*60000).toISOString().slice(0,19),maker:null,makerId:null,reviewed:false,events:[],payments:[]}
    event(order,'BOOKED','演示预约已创建');state.orders.push(order);slot.usedCount++;save();return orderView(order,'CUSTOMER')
  }
  if(p==='/orders'||p==='/staff/orders'||p==='/admin/workspace/orders')return pageOrders(url,p==='/orders'?'CUSTOMER':'STAFF')
  if(p==='/staff/directory')return state.accounts.filter(a=>a.role==='STAFF'&&a.enabled).map(a=>({id:a.id,nickname:a.nickname}))
  if(p==='/staff/handovers'){
    if(method==='GET')return state.handovers
    const item={id:stamp(),staff:actor(),createdAt:now(),note:body.note,pending:state.orders.filter(o=>o.status==='PENDING_ACCEPT').length,ready:state.orders.filter(o=>o.status==='READY_FOR_PICKUP').length};state.handovers.unshift(item);save();return item
  }
  if(p==='/staff/pickup/check'||p==='/staff/pickup/confirm'){
    const order=state.orders.find(o=>o.orderNo===body.orderNo&&o.code===body.code&&o.status==='READY_FOR_PICKUP')||fail('订单号或取货码不正确')
    if(p.endsWith('confirm')){order.completedAt=now();event(order,'PICKUP_CONFIRMED','取货已确认','COMPLETED');save()}
    return orderView(order,'STAFF')
  }
  if(/^\/(orders|staff\/orders|admin\/workspace\/orders)\/\d+/.test(p)){
    const pieces=p.split('/'),orderId=Number(pieces.find(x=>/^\d+$/.test(x))),order=state.orders.find(o=>Number(o.id)===orderId)||fail('订单不存在',404),tail=pieces.at(-1)
    if(tail==='timeline')return {events:order.events||[],payments:order.payments||[],reviews:order.review?[order.review]:[]}
    if(method==='GET')return orderView(order,session?.role)
    if(tail==='pay'){
      if(body.success){order.payStatus='PAID';order.payments.push({tradeNo:'DEMO'+stamp(),action:'PAY',amount:order.price,result:'SUCCESS'});event(order,'PAID','演示支付成功','PENDING_ACCEPT')}
      else event(order,'PAY_FAILED','演示支付失败')
    }else if(tail==='cancel'||tail==='reject'){
      if(order.payStatus==='PAID'){order.payStatus='REFUNDED';order.payments.push({tradeNo:'DEMO'+stamp(),action:'REFUND',amount:order.price,result:'SUCCESS'})}
      order.cancelReason=body.reason;const reserved=state.slots.find(s=>s.id===order.slotId);if(reserved)reserved.usedCount=Math.max(0,reserved.usedCount-1)
      event(order,tail==='reject'?'REJECT':'CANCEL',body.reason,'CANCELLED')
    }else if(tail==='accept'){order.makerId=session.id;order.maker=actor();event(order,'ACCEPT','店员开始制作','IN_PROGRESS')}
    else if(tail==='ready'){order.code=String(Math.floor(100000+Math.random()*900000));event(order,'READY','蛋糕已制作完成','READY_FOR_PICKUP')}
    else if(tail==='transfer'){order.makerId=body.staffId;order.maker=find(state.accounts,body.staffId).nickname;event(order,'TRANSFER',body.reason)}
    else if(tail==='notes')event(order,'STAFF_NOTE',body.reason)
    else if(tail==='review'){order.review={score:body.score,content:body.content,createdAt:now()};order.reviewed=true;event(order,'REVIEW','顾客已评价')}
    save();return orderView(order,session?.role)
  }
  if(p==='/admin/reports/summary')return {orderCount:state.orders.length,salesAmount:state.orders.filter(o=>o.status==='COMPLETED').reduce((n,o)=>n+o.price,0)}
  if(p==='/admin/reports/sales')return []
  if(p==='/admin/reports/analytics'){
    const from=url.searchParams.get('from'),to=url.searchParams.get('to'),categoryId=Number(url.searchParams.get('categoryId')||0)
    const selected=state.orders.filter(o=>!categoryId||o.categoryId===categoryId),days=[]
    for(let d=new Date(from+'T12:00');d<=new Date(to+'T12:00');d.setDate(d.getDate()+1)){const date=d.toISOString().slice(0,10);days.push({date,orderCount:selected.filter(o=>o.createdAt.slice(0,10)===date).length,completedOrders:selected.filter(o=>o.completedAt?.slice(0,10)===date).length,salesAmount:selected.filter(o=>o.completedAt?.slice(0,10)===date).reduce((n,o)=>n+o.price,0)})}
    const completed=selected.filter(o=>o.status==='COMPLETED'),top=state.cakes.map(c=>({cakeId:c.id,name:c.name,quantity:completed.filter(o=>o.cakeId===c.id).length,amount:completed.filter(o=>o.cakeId===c.id).reduce((n,o)=>n+o.price,0)})).filter(x=>x.quantity).sort((a,b)=>b.amount-a.amount)
    const distribution=[...new Set(selected.map(o=>o.status))].map(status=>({status,count:selected.filter(o=>o.status===status).length}))
    return {days,top,distribution,salesAmount:days.reduce((n,d)=>n+d.salesAmount,0),orderCount:days.reduce((n,d)=>n+d.orderCount,0),completedOrders:completed.length,refundAmount:selected.filter(o=>o.payStatus==='REFUNDED').reduce((n,o)=>n+o.price,0)}
  }
  if(p==='/admin/logs')return paginate(state.logs,url)
  fail('演示版暂不支持此操作：'+p,404)
}
