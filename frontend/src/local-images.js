const database=new Promise((resolve,reject)=>{
  const request=indexedDB.open('meiduo-product-images',1)
  request.onupgradeneeded=()=>request.result.createObjectStore('images')
  request.onsuccess=()=>resolve(request.result)
  request.onerror=()=>reject(request.error)
})
export async function storeImage(key,file){
  const db=await database
  return new Promise((resolve,reject)=>{
    const tx=db.transaction('images','readwrite')
    tx.objectStore('images').put(file,key)
    tx.oncomplete=()=>resolve()
    tx.onerror=()=>reject(tx.error)
    tx.onabort=()=>reject(tx.error)
  })
}
export async function readImages(){
  const db=await database
  return new Promise((resolve,reject)=>{
    const tx=db.transaction('images','readonly'),images=[]
    const cursor=tx.objectStore('images').openCursor()
    cursor.onsuccess=()=>{const row=cursor.result;if(row){images.push([row.key,row.value]);row.continue()}}
    tx.oncomplete=()=>resolve(images)
    tx.onerror=()=>reject(tx.error)
  })
}
