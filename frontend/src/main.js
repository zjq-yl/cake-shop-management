import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import App from './BakeryApp.vue'
import './bakery.css'
import './botanical.css'
import './reservation.css'
import './product-editor.css'

createApp(App).use(ElementPlus).mount('#app')
