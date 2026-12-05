-- Fill the one missing Vietnamese listening-script instruction found in the
-- currently published JLPT catalog. Safe to re-run after a full JLPT reseed.
UPDATE jlpt_transcript_segment t
JOIN jlpt_mondai m ON m.id = t.mondai_id
JOIN jlpt_part p ON p.id = m.part_id
JOIN jlpt_exam e ON e.id = p.exam_id
SET t.text_vi = 'Hãy chọn một phương án phù hợp nhất.'
WHERE e.exam_code = 'N4_2012_12'
  AND m.mondai_number = 1
  AND t.order_index = 5
  AND t.audio_clip_id IS NULL
  AND t.text_ja = '一番いいものを一つ選んでください。'
  AND (t.text_vi IS NULL OR TRIM(t.text_vi) = '');
