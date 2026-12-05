"""Âm Hán Việt cấp từ cho từ vựng của giáo trình soạn tay (seed_data_jlas.sql), mặc định "Tiếng Nhật N2" (textbook 5).

Seed của các giáo trình này không ghi Hán Việt cho từ, nên thẻ flashcard tự tạo từ bài học bị trống. Công cụ này:
1. Lấy từ vựng của giáo trình từ sql/seeds/seed_data_jlas.sql
   (textbook → unit → lesson → lesson_section → content_item → content_vocabulary → vocabulary_entry).
2. Từ có Kanji: lấy âm đã chọn trong data/flashcard_textbook/han_viet_words.json nếu khớp ứng viên từng chữ;
   từ còn lại hỏi AI chọn âm trong danh sách ứng viên của từng chữ (cùng cách han_viet.py làm, cùng kiểm tra `accept`).
3. Từ chỉ viết bằng kana: hỏi AI dạng Kanji thường dùng của từ (あいまい → 曖昧) rồi chọn âm như bước 2. Từ mượn
   (カーブ), từ tượng thanh (うろうろ) hay từ thuần Nhật không có Kanji thì không có Hán Việt, để trống.
4. Ghi cache data/flashcard_textbook/jlas_textbook_han_viet.json (lần sau chỉ hỏi từ mới) và migration dữ liệu
   sql/migrations/100_vocab_han_viet_jlas_n2.sql (+ sqlrun/91_vocab_han_viet_jlas_n2.sql): UPDATE vocabulary_entry
   theo (normalized_expression, normalized_reading), chỉ điền chỗ han_viet còn trống, chạy lại được.

Chạy: python tools/flashcard_textbook/jlas_textbook_han_viet.py [textbook_id ...]     (cần openrouter key như han_viet.py)
      python tools/flashcard_textbook/jlas_textbook_han_viet.py --offline             (chỉ dùng cache, không gọi AI)
"""
from __future__ import annotations

import json
import re
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from han_viet import (BATCH, ROOT, accept, ask, chat_items, compose, kanji_candidates, kanji_slots, openrouter_settings,
                      read_cache, read_json, write_json)

SEED = ROOT / "sql/seeds/seed_data_jlas.sql"
CACHE = ROOT / "data/flashcard_textbook/jlas_textbook_han_viet.json"
MIGRATION = ROOT / "sql/migrations/100_vocab_han_viet_jlas_n2.sql"
RUN_COPY = ROOT / "sqlrun/91_vocab_han_viet_jlas_n2.sql"
NO_KANJI = "-"  # cache marker: the AI said the kana word has no usual Kanji form

STR = r"'((?:[^'\\]|\\.|'')*)'"
NUM = r"(\d+|NULL)"


def unquote(value: str) -> str:
    return value.replace("''", "'").replace("\\'", "'").replace("\\\\", "\\")


def rows(table: str, pattern: str) -> list[tuple]:
    """Value tuples of every INSERT INTO <table> block of the seed, matched line by line."""
    text = SEED.read_text(encoding="utf-8")
    found = []
    for block in re.finditer(r"INSERT INTO " + table + r" \([^)]*\) VALUES\n(.*?);\n", text, re.S):
        found.extend(re.findall(r"^\(" + pattern, block.group(1), re.M))
    return found


def textbook_words(textbook_ids: set[int]) -> list[dict]:
    units = {int(u) for u, t in rows("unit", r"(\d+), (\d+),") if int(t) in textbook_ids}
    lessons = {int(l) for l, u in rows("lesson", r"(\d+), (\d+),") if int(u) in units}
    sections = {int(s) for s, l in rows("lesson_section", r"(\d+), (\d+),") if int(l) in lessons}
    items = {int(i) for i, s in rows("content_item", r"(\d+), (\d+),") if int(s) in sections}
    vocab_ids = {int(v) for i, v in rows("content_vocabulary", r"(\d+), (\d+)\)") if int(i) in items}
    words = []
    for row in rows("vocabulary_entry", r"(\d+), " + ", ".join([STR] * 5)):
        if int(row[0]) in vocab_ids:
            words.append({"id": int(row[0]), "word": unquote(row[1]), "key": unquote(row[2]),
                          "reading": unquote(row[3]), "key_reading": unquote(row[4]), "meaning": unquote(row[5])})
    return words


KANA_SYSTEM = """Bạn là chuyên gia từ vựng Nhật–Việt. Mỗi mục là một từ tiếng Nhật đang viết bằng kana.
Nếu từ đó có dạng viết Kanji THÔNG DỤNG trong từ điển (ví dụ あいまい → 曖昧, あかんぼう → 赤ん坊, へる → 減る,
ごくろうさま → ご苦労様) thì ghi "kanji" là dạng đó và "hv" là âm Hán Việt của từng chữ Kanji, chọn MỘT âm trong
"options" nếu bạn được cho options (không có thì ghi âm chuẩn), viết HOA, cách nhau một dấu cách, số âm bằng số chữ Kanji.
Từ mượn (カーブ), từ tượng thanh/tượng hình (うろうろ), thán từ, hoặc từ không có dạng Kanji thông dụng: "kanji": null.
Trả ĐÚNG JSON thuần: {"items":[{"id":0,"kanji":"曖昧","hv":"ÁI MUỘI"}]}"""


def ask_kana(batch: list[dict], table: dict[str, list[str]], settings) -> dict[str, str]:
    items = [{"id": i, "word": w["word"], "reading": w["reading"], "meaning": w["meaning"]} for i, w in enumerate(batch)]
    result = {}
    for answer in chat_items(KANA_SYSTEM, items, settings):
        index = answer.get("id")
        if not (isinstance(index, int) and 0 <= index < len(batch)):
            continue
        kanji = (answer.get("kanji") or "").strip()
        word = batch[index]["word"]
        if not kanji or not kanji_slots(kanji):
            result[word] = NO_KANJI
            continue
        hv = accept(kanji, answer.get("hv", ""), table)
        if hv:
            result[word] = hv
    return result


def resolve(words: list[dict], offline: bool) -> dict[str, str]:
    table = kanji_candidates()
    textbook_cache = read_cache()
    known = read_json(CACHE)
    cache: dict[str, str] = {}
    for w in words:
        word = w["word"]
        if word in known:
            cache[word] = known[word]
        elif kanji_slots(word) and word in textbook_cache and accept(word, textbook_cache[word], table):
            cache[word] = textbook_cache[word]
    pending_kanji = [w for w in words if kanji_slots(w["word"]) and w["word"] not in cache]
    pending_kana = [w for w in words if not kanji_slots(w["word"]) and w["word"] not in cache]
    print(f"{len(words)} từ: {len(cache)} đã có, cần hỏi {len(pending_kanji)} từ có Kanji và {len(pending_kana)} từ kana.")
    if not offline and (pending_kanji or pending_kana):
        settings = openrouter_settings()
        jobs = [(ask, pending_kanji[i:i + BATCH]) for i in range(0, len(pending_kanji), BATCH)]
        jobs += [(ask_kana, pending_kana[i:i + BATCH]) for i in range(0, len(pending_kana), BATCH)]
        with ThreadPoolExecutor(max_workers=6) as pool:
            for done, answers in enumerate(pool.map(lambda job: job[0](job[1], table, settings), jobs), 1):
                cache.update(answers)
                print(f"  {done}/{len(jobs)} lô, cache {len(cache)} từ")
        write_json(CACHE, cache)
    # A Kanji word the AI could not settle still gets the first reading of each character.
    for w in words:
        if w["word"] not in cache and kanji_slots(w["word"]):
            composed = compose(w["word"], table)
            if composed:
                cache[w["word"]] = composed
    return cache


def sql_text(value: str) -> str:
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def write_migration(words: list[dict], values: dict[str, str]) -> dict[tuple[str, str], str]:
    updates = {}
    for w in words:
        hv = values.get(w["word"])
        if not hv or hv == NO_KANJI:
            continue
        # A kana word keeps the reading of its Kanji form only when that form has two Kanji or more (あいまい 曖昧
        # ÁI MUỘI): one syllable is mostly a verb stem or a piece of a phrase (そういえば → NGÔN), which misleads.
        if not kanji_slots(w["word"]) and len(hv.split()) < 2:
            continue
        updates.setdefault((w["key"], w["key_reading"]), hv)
    lines = [
        "-- [JLAS-HANVIET-N2] Âm Hán Việt cấp từ cho từ vựng giáo trình \"Tiếng Nhật N2\" (seed_data_jlas.sql).",
        "-- GENERATED by tools/flashcard_textbook/jlas_textbook_han_viet.py — đừng sửa tay, sửa cache rồi chạy lại.",
        "-- Tìm từ theo (normalized_expression, normalized_reading) vì id từ vựng khác nhau giữa các DB; chỉ điền chỗ",
        "-- han_viet còn trống nên chạy lại được. Chạy sau các seed và sau 088_vocab_merge_duplicates.sql.",
        "SET NAMES utf8mb4;",
        "",
    ]
    for (key, reading), hv in sorted(updates.items()):
        lines.append(f"UPDATE vocabulary_entry SET han_viet = {sql_text(hv)} WHERE normalized_expression = {sql_text(key)}"
                     f" AND normalized_reading = {sql_text(reading)} AND (han_viet IS NULL OR han_viet = '');")
    text = "\n".join(lines) + "\n"
    MIGRATION.write_text(text, encoding="utf-8")
    if RUN_COPY.parent.exists():
        RUN_COPY.write_text(text, encoding="utf-8")
    return updates


def main(argv: list[str]) -> None:
    offline = "--offline" in argv
    ids = {int(a) for a in argv if a.isdigit()} or {5}
    words = textbook_words(ids)
    values = resolve(words, offline)
    updates = write_migration(words, values)
    kana_none = sorted({w["word"] for w in words if (w["key"], w["key_reading"]) not in updates})
    print(f"Migration: {len(updates)} cặp (từ, cách đọc) có Hán Việt / {len(words)} từ của giáo trình.")
    print(f"Không có Hán Việt ({len(kana_none)}): " + ", ".join(kana_none[:60]) + (" …" if len(kana_none) > 60 else ""))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1:])
