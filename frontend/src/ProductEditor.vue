<script setup>
defineProps({product:Object,library:Array,img:Function,preview:String,filename:String,error:String,loading:Boolean,categories:Array})
defineEmits(['upload','choose'])
</script>
<template><div class="product-editor">
  <label for="product-name">商品名称</label><el-input id="product-name" v-model="product.name" placeholder="请输入蛋糕名称" maxlength="50"/>
  <label for="product-category">商品分类</label><el-select id="product-category" v-model="product.category"><el-option v-for="c in categories" :key="c" :value="c"/></el-select>
  <label>商品图片</label><div class="product-upload"><img v-if="preview||product.image" :src="preview||img(product)" alt="商品图片预览"><div v-else class="upload-placeholder">＋<small>添加一张蛋糕照片</small></div><div class="upload-controls"><label class="upload-button" for="product-image-file">{{preview||product.image?'上传 / 更换图片':'上传商品图片'}}</label><input id="product-image-file" class="file-input" type="file" accept="image/jpeg,image/png,image/webp" :disabled="loading" @change="$emit('upload',$event)"><p>{{loading?'正在读取图片…':filename||'支持 JPG、PNG、WebP，最大 10 MB'}}</p><small>图片保存在当前浏览器，刷新后仍可使用。</small></div></div><p v-if="error" class="upload-error" role="alert">{{error}}</p>
  <el-select :model-value="preview?'':product.image" placeholder="也可以选择已有商品图片" clearable @update:model-value="$emit('choose',$event)"><el-option v-for="p in library" :key="p.id" :label="p.name" :value="p.image"/></el-select>
  <label>可售尺寸与价格</label><p class="size-help">勾选实际提供的尺寸，每个尺寸单独定价。</p><div class="variant-editor"><div v-for="v in product.variants" :key="v.size" class="variant-edit-row" :class="{disabled:!v.enabled}"><el-checkbox v-model="v.enabled" :aria-label="'启用'+v.size">{{v.size}}</el-checkbox><span v-if="!v.enabled">暂不提供</span><div class="variant-price"><span>¥</span><el-input-number v-model="v.price" :aria-label="v.size+'价格'" :disabled="!v.enabled" :min="0.01" :precision="2" :step="10" :controls="false"/></div></div></div>
  <label for="product-description">商品介绍</label><el-input id="product-description" v-model="product.description" type="textarea" :rows="3" placeholder="介绍蛋糕口味、配料或特色"/>
  <label class="product-active"><span>上架商品</span><el-switch v-model="product.active"/></label>
</div></template>
