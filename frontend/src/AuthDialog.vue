<script setup>
import {ref} from 'vue'
import {ElMessage} from 'element-plus'
import {api} from './api'
import {currentUser, authVisible} from './auth'
const mode=ref('login'), phone=ref(''), password=ref(''), nickname=ref(''), busy=ref(false), error=ref('')
async function submit() {
  if(busy.value)return
  error.value=''
  if(!/^1\d{10}$/.test(phone.value)){error.value='请输入11位手机号';return}
  if(mode.value==='register' && (password.value.length<8 || !nickname.value.trim())){error.value='请填写昵称和至少8位密码';return}
  busy.value=true
  try {
    currentUser.value=await api('/auth/'+mode.value,{method:'POST',body:{phone:phone.value,password:password.value,nickname:nickname.value}})
    password.value='';authVisible.value=false;ElMessage.success('欢迎，'+currentUser.value.nickname)
  }catch(e){error.value=e.message}finally{busy.value=false}
}
</script>
<template>
  <el-dialog v-model="authVisible" :title="mode==='login'?'欢迎来到莓朵':'注册莓朵账号'" width="min(420px,94vw)" :close-on-click-modal="!busy">
    <form @submit.prevent="submit">
      <label for="auth-phone">手机号</label><el-input id="auth-phone" v-model="phone" autocomplete="username" maxlength="11"/>
      <template v-if="mode==='register'"><label for="auth-name">昵称</label><el-input id="auth-name" v-model="nickname" maxlength="40" autocomplete="nickname"/></template>
      <label for="auth-password">密码</label><el-input id="auth-password" v-model="password" type="password" show-password :autocomplete="mode==='login'?'current-password':'new-password'" maxlength="72"/>
      <p v-if="error" role="alert" class="form-error">{{error}}</p>
      <button type="submit" class="primary wide" :disabled="busy">{{busy?'请稍候…':mode==='login'?'登录':'注册并登录'}}</button>
      <button type="button" class="wide" :disabled="busy" @click="mode=mode==='login'?'register':'login';error=''">{{mode==='login'?'还没有账号？注册顾客账号':'已有账号，返回登录'}}</button>
    </form>
  </el-dialog>
</template>
