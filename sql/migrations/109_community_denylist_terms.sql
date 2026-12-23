-- [JLAS2-37] Bổ sung từ cấm (moderation_policy, policy_type = TERM) cho bài viết + bình luận Cộng đồng:
-- chửi tục / viết tắt tiếng Việt, xúc phạm, đe doạ bạo lực, 18+. Dùng chung bộ lọc với flashcard, shadowing...
-- Chạy lại được nhiều lần (INSERT IGNORE theo uk_moderation_policy). Admin tắt / sửa từng từ ở trang Denylist.
--
-- Cách so khớp (ContentModerationService):
--   * config_json NULL: bỏ dấu tiếng Việt (đ → d), không phân biệt hoa thường, theo ranh giới từ
--     ("dm" bắt "đm", "ĐM", "dm."; không bắt "admin"). Chỉ dùng cho từ không trùng với chữ bình thường khi bỏ dấu.
--   * {"accentSensitive": true}: giữ nguyên dấu, vì bỏ dấu sẽ trùng chữ thường
--     (vd. "làm tình" ~ "làm tính", "chịch" ~ "chích", "giết mày" ~ "giặt máy").
--   * BLOCK: từ chối ngay. REVIEW: Cộng đồng cũng từ chối (nội dung nhạy cảm), module khác đưa vào hàng chờ duyệt.
SET NAMES utf8mb4;

INSERT IGNORE INTO moderation_policy (policy_type, policy_key, language, action, config_json, is_active) VALUES
-- BLOCK, tiếng Việt viết tắt / không dấu
('TERM','dm','ALL','BLOCK',NULL,1),('TERM','dmm','ALL','BLOCK',NULL,1),('TERM','dcm','ALL','BLOCK',NULL,1),
('TERM','dkm','ALL','BLOCK',NULL,1),('TERM','dmcs','ALL','BLOCK',NULL,1),('TERM','vcl','ALL','BLOCK',NULL,1),
('TERM','vkl','ALL','BLOCK',NULL,1),('TERM','vcc','ALL','BLOCK',NULL,1),('TERM','clgt','ALL','BLOCK',NULL,1),
('TERM','clm','ALL','BLOCK',NULL,1),('TERM','cmm','ALL','BLOCK',NULL,1),('TERM','loz','ALL','BLOCK',NULL,1),
('TERM','dit con me','ALL','BLOCK',NULL,1),('TERM','dit cu','ALL','BLOCK',NULL,1),('TERM','du con me','ALL','BLOCK',NULL,1),
('TERM','con me may','ALL','BLOCK',NULL,1),
('TERM','thu dam','ALL','BLOCK',NULL,1),('TERM','phim heo','ALL','BLOCK',NULL,1),('TERM','phim sex','ALL','BLOCK',NULL,1),
('TERM','clip sex','ALL','BLOCK',NULL,1),('TERM','clip nong','ALL','BLOCK',NULL,1),
-- BLOCK, tiếng Việt giữ dấu
('TERM','đĩ','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','đụ má','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','đụ mẹ','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','mẹ mày','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','má mày','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','cha mày','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','đồ chó','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','chó đẻ','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','con chó này','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','óc lợn','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','óc heo','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','thằng ngu','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','con ngu','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','ngu như chó','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','ngu như bò','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','súc vật','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','mất dạy','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','kặc','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','cu bự','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','chịch','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','xoạc','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','nứng','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','làm tình','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','bú cu','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','bú lồn','ALL','BLOCK','{"accentSensitive": true}',1),
-- BLOCK, đe doạ bạo lực
('TERM','giết mày','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','tao giết','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','chém chết','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','đâm chết','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','đánh chết','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','mày chết đi','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','đi chết đi','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','xử đẹp mày','ALL','BLOCK','{"accentSensitive": true}',1),
('TERM','tạt axit','ALL','BLOCK','{"accentSensitive": true}',1),('TERM','đặt bom','ALL','BLOCK','{"accentSensitive": true}',1),
-- BLOCK, tiếng Anh
('TERM','fuck','ALL','BLOCK',NULL,1),('TERM','fucking','ALL','BLOCK',NULL,1),('TERM','fucker','ALL','BLOCK',NULL,1),
('TERM','wtf','ALL','BLOCK',NULL,1),('TERM','bitch','ALL','BLOCK',NULL,1),('TERM','asshole','ALL','BLOCK',NULL,1),
('TERM','cunt','ALL','BLOCK',NULL,1),('TERM','pussy','ALL','BLOCK',NULL,1),('TERM','whore','ALL','BLOCK',NULL,1),
('TERM','slut','ALL','BLOCK',NULL,1),('TERM','nigger','ALL','BLOCK',NULL,1),('TERM','nigga','ALL','BLOCK',NULL,1),
('TERM','hentai','ALL','BLOCK',NULL,1),('TERM','jav','ALL','BLOCK',NULL,1),('TERM','blowjob','ALL','BLOCK',NULL,1),
('TERM','i will kill you','ALL','BLOCK',NULL,1),('TERM','kill you','ALL','BLOCK',NULL,1),
-- BLOCK, tiếng Nhật. So khớp theo chuỗi con và bỏ dấu ゛゜ ("ばか" thành "はか" → trùng "はかる", "博士"), nên chỉ
-- dùng cụm đủ dài / chữ Hán; không đưa từ ngắn dễ trùng (バカ ⊂ バカンス, 変態 = biến thái sinh học, 風俗 = phong tục).
-- Hiragana và katakana không tự quy đổi cho nhau: cần cả hai dạng.
-- chửi / xúc phạm
('TERM','馬鹿野郎','ALL','BLOCK',NULL,1),('TERM','バカヤロウ','ALL','BLOCK',NULL,1),('TERM','バカヤロー','ALL','BLOCK',NULL,1),
('TERM','ばかやろう','ALL','BLOCK',NULL,1),('TERM','クソ野郎','ALL','BLOCK',NULL,1),('TERM','糞野郎','ALL','BLOCK',NULL,1),
('TERM','くそやろう','ALL','BLOCK',NULL,1),('TERM','クソヤロウ','ALL','BLOCK',NULL,1),('TERM','クソったれ','ALL','BLOCK',NULL,1),
('TERM','くそったれ','ALL','BLOCK',NULL,1),('TERM','クソババア','ALL','BLOCK',NULL,1),('TERM','クソジジイ','ALL','BLOCK',NULL,1),
('TERM','クズ野郎','ALL','BLOCK',NULL,1),('TERM','ゴミ人間','ALL','BLOCK',NULL,1),('TERM','ごみにんげん','ALL','BLOCK',NULL,1),
('TERM','消えろカス','ALL','BLOCK',NULL,1),('TERM','キチガイ','ALL','BLOCK',NULL,1),('TERM','きちがい','ALL','BLOCK',NULL,1),
('TERM','気違い','ALL','BLOCK',NULL,1),('TERM','ガイジ','ALL','BLOCK',NULL,1),('TERM','池沼','ALL','BLOCK',NULL,1),
('TERM','ブスが','ALL','BLOCK',NULL,1),('TERM','キモいんだよ','ALL','BLOCK',NULL,1),('TERM','生きる価値ない','ALL','BLOCK',NULL,1),
-- đe doạ bạo lực
('TERM','死ねよ','ALL','BLOCK',NULL,1),('TERM','しねよ','ALL','BLOCK',NULL,1),('TERM','氏ね','ALL','BLOCK',NULL,1),
('TERM','タヒね','ALL','BLOCK',NULL,1),('TERM','死んでしまえ','ALL','BLOCK',NULL,1),('TERM','しんでしまえ','ALL','BLOCK',NULL,1),
('TERM','殺してやる','ALL','BLOCK',NULL,1),('TERM','ころしてやる','ALL','BLOCK',NULL,1),('TERM','コロシテヤル','ALL','BLOCK',NULL,1),
('TERM','ぶち殺','ALL','BLOCK',NULL,1),('TERM','ぶちころ','ALL','BLOCK',NULL,1),('TERM','殴り殺','ALL','BLOCK',NULL,1),
('TERM','刺し殺','ALL','BLOCK',NULL,1),('TERM','刺してやる','ALL','BLOCK',NULL,1),('TERM','焼き殺','ALL','BLOCK',NULL,1),
('TERM','ぶん殴ってやる','ALL','BLOCK',NULL,1),('TERM','自殺しろ','ALL','BLOCK',NULL,1),('TERM','首吊れ','ALL','BLOCK',NULL,1),
('TERM','首を吊れ','ALL','BLOCK',NULL,1),('TERM','爆破してやる','ALL','BLOCK',NULL,1),
-- 18+
('TERM','ヤリマン','ALL','BLOCK',NULL,1),('TERM','やりまん','ALL','BLOCK',NULL,1),('TERM','ヤリチン','ALL','BLOCK',NULL,1),
('TERM','オナニー','ALL','BLOCK',NULL,1),('TERM','おなにー','ALL','BLOCK',NULL,1),('TERM','おっぱい','ALL','BLOCK',NULL,1),
('TERM','オッパイ','ALL','BLOCK',NULL,1),('TERM','巨乳','ALL','BLOCK',NULL,1),('TERM','爆乳','ALL','BLOCK',NULL,1),
('TERM','乳首','ALL','BLOCK',NULL,1),('TERM','射精','ALL','BLOCK',NULL,1),('TERM','勃起','ALL','BLOCK',NULL,1),
('TERM','手コキ','ALL','BLOCK',NULL,1),('TERM','パイズリ','ALL','BLOCK',NULL,1),('TERM','セフレ','ALL','BLOCK',NULL,1),
('TERM','援交','ALL','BLOCK',NULL,1),('TERM','援助交際','ALL','BLOCK',NULL,1),('TERM','パパ活','ALL','BLOCK',NULL,1),
('TERM','av女優','ALL','BLOCK',NULL,1),('TERM','エロ本','ALL','BLOCK',NULL,1),('TERM','エロ漫画','ALL','BLOCK',NULL,1),
('TERM','エロゲ','ALL','BLOCK',NULL,1),('TERM','乱交','ALL','BLOCK',NULL,1),('TERM','輪姦','ALL','BLOCK',NULL,1),
('TERM','淫乱','ALL','BLOCK',NULL,1),('TERM','痴女','ALL','BLOCK',NULL,1),('TERM','生ハメ','ALL','BLOCK',NULL,1),
('TERM','エッチしよう','ALL','BLOCK',NULL,1),('TERM','えっちしよう','ALL','BLOCK',NULL,1),('TERM','18禁','ALL','BLOCK',NULL,1),
-- romaji
('TERM','bakayarou','ALL','BLOCK',NULL,1),('TERM','bakayaro','ALL','BLOCK',NULL,1),('TERM','kusoyarou','ALL','BLOCK',NULL,1),
('TERM','yariman','ALL','BLOCK',NULL,1),('TERM','chinpo','ALL','BLOCK',NULL,1),('TERM','chinko','ALL','BLOCK',NULL,1),
('TERM','manko','ALL','BLOCK',NULL,1),('TERM','oppai','ALL','BLOCK',NULL,1),('TERM','koroshite yaru','ALL','BLOCK',NULL,1),
-- REVIEW
('TERM','sex','ALL','REVIEW',NULL,1),('TERM','shit','ALL','REVIEW',NULL,1),('TERM','tự sát','ALL','REVIEW','{"accentSensitive": true}',1),
('TERM','khỏa thân','ALL','REVIEW','{"accentSensitive": true}',1),('TERM','khoả thân','ALL','REVIEW','{"accentSensitive": true}',1);

-- "deo ma" (không dấu) từ nay khớp cả "đeo mà" vì đ → d; "đéo" (giữ dấu) đã bắt dạng có dấu.
UPDATE moderation_policy SET config_json = '{"accentSensitive": true}'
WHERE policy_type = 'TERM' AND policy_key = 'deo ma' AND language = 'ALL' AND config_json IS NULL;
