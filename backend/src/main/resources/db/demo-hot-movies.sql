-- Manual, repeatable demonstration data. choice=2 means currently showing.
-- Not registered in spring.sql.init: starting the application never imports these rows.
-- Movie names, cast, scores and show dates below are fictional demo data.
INSERT INTO movie_content
 (movie_name,english_name,style,huang,start,duration,score_name,score,score_number,number,content,zhuyan,address,url,choice)
SELECT '星海远航（演示）','Star Voyage Demo','科幻 冒险','向星海出发的演示故事',
 '2026.11.29 演示上映 125分钟','125分钟','演示评分','8.8','100人评（演示）','200人想看（演示）',
 '仅用于搜索、列表及购票测试的虚构影片：宇航员团队携手寻找失落的星际信号。',
 '主演：林川 许星（演示演员）','中国大陆','/icon/12 (2).jpg',2
WHERE NOT EXISTS (SELECT 1 FROM movie_content WHERE english_name='Star Voyage Demo');

INSERT INTO movie_content
 (movie_name,english_name,style,huang,start,duration,score_name,score,score_number,number,content,zhuyan,address,url,choice)
SELECT '城市追光（演示）','City Lights Demo','剧情 励志','在城市中追寻梦想',
 '2026.11.29 演示上映 108分钟','108分钟','演示评分','8.6','80人评（演示）','160人想看（演示）',
 '仅用于测试的虚构影片：青年摄影师与社区伙伴共同记录城市的温暖瞬间。',
 '主演：陈予 周宁（演示演员）','中国大陆','/icon/14(2).jpg',2
WHERE NOT EXISTS (SELECT 1 FROM movie_content WHERE english_name='City Lights Demo');

INSERT INTO movie_content
 (movie_name,english_name,style,huang,start,duration,score_name,score,score_number,number,content,zhuyan,address,url,choice)
SELECT '夏日回声（演示）','Summer Echo Demo','青春 音乐','让夏日旋律再次响起',
 '2026.11.29 演示上映 115分钟','115分钟','演示评分','8.5','90人评（演示）','180人想看（演示）',
 '仅用于测试的虚构影片：一支校园乐队重新相聚，在音乐中找回勇气。',
 '主演：苏晴 陆远（演示演员）','中国大陆','/icon/15(2).jpg',2
WHERE NOT EXISTS (SELECT 1 FROM movie_content WHERE english_name='Summer Echo Demo');

INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','14:00','16:05散','国语2D','演示影厅','33.8起','VIP 28.8元起'
FROM movie_content m WHERE m.english_name='Star Voyage Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='14:00');
INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','19:00','21:05散','国语2D','演示影厅','33.8起','VIP 28.8元起'
FROM movie_content m WHERE m.english_name='Star Voyage Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='19:00');
INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','14:30','16:18散','国语2D','演示影厅','39.9起','VIP 34.9元起'
FROM movie_content m WHERE m.english_name='City Lights Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='14:30');
INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','19:30','21:18散','国语2D','演示影厅','39.9起','VIP 34.9元起'
FROM movie_content m WHERE m.english_name='City Lights Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='19:30');
INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','15:00','16:55散','国语2D','演示影厅','29.9起','VIP 24.9元起'
FROM movie_content m WHERE m.english_name='Summer Echo Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='15:00');
INSERT INTO buyTicket (id,movie_name,time,time_start,time_end,type,seat,price,vip_price)
SELECT m.id,m.movie_name,'11月29日','20:00','21:55散','国语2D','演示影厅','29.9起','VIP 24.9元起'
FROM movie_content m WHERE m.english_name='Summer Echo Demo'
AND NOT EXISTS (SELECT 1 FROM buyTicket b WHERE b.id=m.id AND b.time='11月29日' AND b.time_start='20:00');
