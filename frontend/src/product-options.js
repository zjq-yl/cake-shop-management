export const cakeSizes=['6 寸','8 寸']
export function editableVariants(product){
  return cakeSizes.map(size=>{
    const existing=product.variants?.find(v=>v.size===size)
    return existing?{...existing}:{size,enabled:!Array.isArray(product.variants),price:Number(product.price||168)+(size==='8 寸'?40:0)}
  })
}
export const availableVariants=product=>editableVariants(product).filter(v=>v.enabled&&Number.isFinite(Number(v.price))&&Number(v.price)>0)
export const startingPrice=product=>Math.min(...availableVariants(product).map(v=>Number(v.price)))
