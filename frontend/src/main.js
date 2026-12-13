import { createApp } from 'vue'
import {ElInput,ElInputNumber,ElSelect,ElOption,ElDialog,ElEmpty,ElCheckbox,ElCheckboxGroup,ElRadioGroup,ElRadioButton,ElSwitch,ElRate,ElPagination,ElLoading,ElConfigProvider} from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import {h} from 'vue'
import 'element-plus/dist/index.css'
import App from './BakeryApp.vue'
import './bakery.css'
import './botanical.css'
import './reservation.css'
import './product-editor.css'

const app=createApp({render:()=>h(ElConfigProvider,{locale:zhCn},()=>h(App))})
for(const component of [ElInput,ElInputNumber,ElSelect,ElOption,ElDialog,ElEmpty,ElCheckbox,ElCheckboxGroup,ElRadioGroup,ElRadioButton,ElSwitch,ElRate,ElPagination])app.component(component.name,component)
app.use(ElLoading).mount('#app')
