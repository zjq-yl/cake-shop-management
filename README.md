# 莓朵 · 蛋糕店前端

Vue 3 + Vite + Element Plus + ECharts，本地前端演示，无后端。数据保存在当前浏览器的 `meiduo-rebuild-v1` localStorage 中，身份切换用于演示。

## 启动

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

打开终端显示的地址。生产构建：`npm.cmd run build`；预览：`npm.cmd run preview`。

## 功能

- 管理员：经营概览、商品管理、预约时段、订单管理、账号管理、公告管理、销售统计、操作日志。
- 店员：工作台、待接单、制作看板、待取货、取货核销、历史订单、交班清单。
- 顾客：首页、蛋糕选购、预约、我的订单、门店公告、个人中心。

顾客提交预约后，切换店员接单、完成制作，再使用顾客订单中的六位取货码核销。管理操作会写入本地操作日志。销售额根据已交付订单计算，预约容量根据未取消订单计算。

## 文件

- `frontend/src/BakeryApp.vue`：三种身份的页面与交互。
- `frontend/src/meiduo-data.js`：商品及初始演示数据。
- `frontend/src/BakeryIcon.vue`：图标。
- `frontend/src/bakery.css`、`botanical.css`：布局与白底主题。
- `frontend/public/images`：十八张商品照片与三张宣传、装饰图。生成素材的提示词保存在同名 `.prompt.txt` 中。

商品新增与编辑支持本地图片上传（JPG、PNG、WebP，最大 10 MB），图片保存在当前浏览器的 IndexedDB 中，刷新后可继续显示。商品可单独启用 6 寸、8 寸并分别定价；顾客只能预约已启用的尺寸，订单保存下单时的尺寸及价格。

账号管理仅模拟前端交互，不提供真实鉴权；数据不会发送至服务器。
