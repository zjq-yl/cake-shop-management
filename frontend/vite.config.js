import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({mode})=>({
  base:mode==='demo'?'./':'/',
  plugins:[vue()],
  server:{proxy:{'/api':{target:process.env.VITE_API_TARGET||'http://localhost:8080',changeOrigin:true},'/uploads':{target:process.env.VITE_API_TARGET||'http://localhost:8080',changeOrigin:true}}}
}))
