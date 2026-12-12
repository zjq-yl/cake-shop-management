CREATE TEMPORARY TABLE catalog_seed (
    cake_name VARCHAR(80) NOT NULL,
    category_name VARCHAR(40) NOT NULL,
    base_price DECIMAL(10,2) NOT NULL,
    image_url VARCHAR(512) NOT NULL,
    description VARCHAR(500) NOT NULL,
    sort_no INT NOT NULL
) ENGINE=Memory;

INSERT INTO catalog_seed (cake_name, category_name, base_price, image_url, description, sort_no) VALUES
('云间有你·小熊蛋糕', '奶油蛋糕', 168, '/images/cloud-bear.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 10),
('樱桃来信·奶霜蛋糕', '奶油蛋糕', 158, '/images/cherry-blush.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 20),
('草莓初雪·奶油蛋糕', '奶油蛋糕', 148, '/images/strawberry-dream.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 30),
('星河入梦·心形蛋糕', '慕斯蛋糕', 168, '/images/starry-heart.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 40),
('星愿可可', '巧克力', 158, '/images/cocoa-wish.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 50),
('榛果蓝莓巧克力', '巧克力', 188, '/images/hazelnut-blueberry.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 60),
('微笑可可云朵', '巧克力', 168, '/images/cocoa-smile.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 70),
('青柠晴光·慕斯蛋糕', '慕斯蛋糕', 168, '/images/lime-sunshine.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 80),
('莓果花语', '水果蛋糕', 188, '/images/berry-blossom.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 90),
('桂香橙意', '水果蛋糕', 178, '/images/osmanthus-orange.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 100),
('莓好书光', '水果蛋糕', 188, '/images/berry-booklight.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 110),
('晴光青提', '水果蛋糕', 198, '/images/sunshine-grape.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 120),
('粉樱花信', '奶油蛋糕', 178, '/images/pink-blossom.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 130),
('星愿小兔', '奶油蛋糕', 188, '/images/starry-bunny.png', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 140),
('芒芒柚见', '水果蛋糕', 188, '/images/mango-pomelo.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 150),
('缤纷花园', '水果蛋糕', 198, '/images/fruit-garden.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 160),
('莓果小熊', '水果蛋糕', 198, '/images/berry-bears.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 170),
('夏日西瓜', '水果蛋糕', 168, '/images/summer-watermelon.jpg', '用细腻奶油与满满心意，珍藏每一个值得庆祝的时刻。', 180);

INSERT INTO cake (category_id, name, description, sort_no, on_sale)
SELECT c.id, s.cake_name, s.description, s.sort_no, 1
FROM catalog_seed s JOIN category c ON c.name = s.category_name;

INSERT INTO cake_image (cake_id, url, sort_no)
SELECT c.id, s.image_url, 0 FROM cake c JOIN catalog_seed s ON s.cake_name = c.name;

INSERT INTO cake_option (cake_id, kind, name, price, enabled, sort_no)
SELECT c.id, 'SIZE', '6 寸', s.base_price, 1, 10
FROM cake c JOIN catalog_seed s ON s.cake_name = c.name;

INSERT INTO cake_option (cake_id, kind, name, price, enabled, sort_no)
SELECT c.id, 'SIZE', '8 寸', s.base_price + 40, 1, 20
FROM cake c JOIN catalog_seed s ON s.cake_name = c.name;

DROP TEMPORARY TABLE catalog_seed;

INSERT INTO booking_day (biz_date, enabled) VALUES (CURRENT_DATE, 1);
INSERT INTO pickup_slot (day_id, start_time, end_time, capacity, enabled)
SELECT id, '14:00:00', '15:00:00', 20, 1 FROM booking_day WHERE biz_date = CURRENT_DATE;
INSERT INTO pickup_slot (day_id, start_time, end_time, capacity, enabled)
SELECT id, '15:00:00', '16:00:00', 20, 1 FROM booking_day WHERE biz_date = CURRENT_DATE;
INSERT INTO pickup_slot (day_id, start_time, end_time, capacity, enabled)
SELECT id, '16:00:00', '17:00:00', 20, 1 FROM booking_day WHERE biz_date = CURRENT_DATE;
