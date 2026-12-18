/* [JLAS-W0108] jpath-study.js — the study card screen of the JLPT path (/learning/jlpt/study?session=).
 *
 * Draws one card of GET /api/learning/jlpt/sessions/{id} (JpathSessionView: steps, minutesLeft, current, upcoming;
 * JpathCardView per card). Every text goes through JpathDisplay.esc / JpathFurigana.toRuby.
 *
 * window.JpathStudy:
 *   RATINGS, RATING_LABEL, STEP_LABEL
 *   intervalLabel(rating, days)        FORGOT or < 1 → "< 1 ngày"; < 30 "{d} ngày"; < 365 "{round(d/30)} tháng";
 *                                      else "{1 decimal, comma} năm"
 *   cardHtml(card, display, flipped, state?)
 *                                      the card body; state.retype = {message, verdict} once a RETYPE was answered
 *   ratingButtonsHtml(card, flipped, state?)
 *                                      .jp-rate-bar: NEW 2 buttons, REVIEW "Lật thẻ (Space)" then 4 buttons with the
 *                                      spaced interval, GRAMMAR "Tiếp", RETYPE "Tiếp" after the answer
 *   stepsHtml(steps, minutesLeft, tab) "Ôn 18 → Từ mới 6/20 → … · ~22 phút còn lại" (split tab: "Từ vựng")
 *   keyAction(key, ctx)                {type: AUDIO|FLIP|RATE|TOGGLE_FURIGANA|SUBMIT, rating?} | null;
 *                                      ctx = {card, flipped, inputFocused, modifier, retypeDone}
 *   controlPatch(display, control, font) → {display, patch}; bindControls(el, {display, saver, onChange})
 *   initFlow(session) → {session, cards:[current, ...upcoming], position, total, flipped, retype, ...}
 *   reduce(flow, action, {uuid, now}) → {flow, event?, effect?}; actions RATE{rating, elapsedMs, code} | FLIP |
 *                                      NEXT | RETYPE_SUBMIT{typed, elapsedMs} | RETYPE_RESULT{outcome?} |
 *                                      SERVER_SYNC{session, pending} | DROPPED{n}; effects {navigate} | {reload} |
 *                                      {issueCheck:{kind, tab, sessionId}} | {play}
 *   stepEffect(flow)                   check step → navigate (token) or issueCheck; no card → done page / reload
 *   classifySwipe(dx, dy, ms), swipeAllowed({selectionText, pointerType}), swipeRating(card, gesture),
 *   newCardEffect(card, display), retypeMessage(verdict?, expected), skipMessage(correct),
 *   shouldShowSwipeHint(display, coarse), swipeHintHtml(), OFFLINE_TEXT, NEED_NETWORK_TEXT, CHECK_NEEDS_NETWORK_TEXT
 *   mountPage(doc)                     wires #jpathStudyRoot: events go through JpathOfflineQueue (one uuid each,
 *                                      flushed at once, again on 'online' and 'pagehide'); a flush answer syncs the
 *                                      session; a REJECTED outcome reloads it and replays the refused and queued
 *                                      ratings on it (rebase); a dropped batch reloads it. Leaving the page or loading
 *                                      the next cards waits until nothing is pending (whenSaved: "Đang lưu", Thử lại)
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathStudy = api;
  if (root && root.document && typeof root.document.getElementById === 'function') {
    var start = function () { if (root.document.getElementById('jpathStudyRoot')) api.mountPage(root.document); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start);
    else start();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt';
  var RATINGS = Object.freeze({ NEW: Object.freeze(['FORGOT', 'REMEMBERED']),
    REVIEW: Object.freeze(['FORGOT', 'HARD', 'GOOD', 'EASY']) });
  var RATING_LABEL = Object.freeze({ FORGOT: 'Chưa nhớ', REMEMBERED: 'Nhớ rồi', HARD: 'Khó', GOOD: 'Nhớ tốt',
    EASY: 'Rất dễ' });
  var STEP_LABEL = Object.freeze({ REVIEW: 'Ôn', VOCAB: 'Từ vựng', KANJI: 'Kanji', GRAMMAR: 'Ngữ pháp', KANA: 'Chữ cái',
    SKILL_QUIZ: 'Quiz ôn' }); // walkthrough 25/11: the skill day's last step is the 10-question quiz
  var SPLIT_VOCAB_LABEL = 'Từ vựng';
  // owner 23/11: Chữ cái counts kana rows like the path page ("Chữ cái 1/4 hàng"); a row counts once its check passed
  var STEP_UNIT = Object.freeze({ REVIEW: ' bước', VOCAB: ' bước', KANJI: ' bước', GRAMMAR: ' bước', KANA: ' hàng', SKILL_QUIZ: ' bước' });
  var CHECK_KINDS = { MICRO_CHECK: true, GROUP_EXERCISE: true };
  var PAGE_CONTEXT = 'STUDY_CARD';

  function D() { return root.JpathDisplay; }
  function F() { return root.JpathFurigana; }
  function esc(v) { return D().esc(v); }
  function has(v) { return v !== null && v !== undefined && v !== ''; }
  function list(v) { return Array.isArray(v) ? v : []; }
  function isCheck(card) { return !!card && !!CHECK_KINDS[card.kind]; }
  function isFlippable(card) {
    return !!card && !isCheck(card) && card.kind !== 'RETYPE' && card.itemType !== 'GRAMMAR'
      && (card.kind === 'REVIEW' || card.kind === 'NEW');
  }

  // ---- labels ---------------------------------------------------------------------------------------------

  function intervalLabel(rating, days) {
    var d = Number(days);
    if (rating === 'FORGOT' || days === null || days === undefined || isNaN(d) || d < 1) return '< 1 ngày';
    if (d < 30) return Math.round(d) + ' ngày';
    if (d < 365) return Math.round(d / 30) + ' tháng';
    return (Math.round(d / 36.5) / 10).toFixed(1).replace('.', ',') + ' năm';
  }

  // ---- card body ------------------------------------------------------------------------------------------

  function attrJson(obj) { return D().dataJson(obj); }

  function line(cls, html) { return html ? '<div class="' + cls + '">' + html + '</div>' : ''; }

  function examplesHtml(card) {
    var html = '';
    list(card.examples).forEach(function (ex) {
      if (!ex) return;
      var body = F().exampleHtml(ex);
      if (!body) return;
      var report = has(ex.code)
        ? ' data-jpath-report="' + attrJson({ targetType: 'EXAMPLE', targetCode: ex.code, pageContext: PAGE_CONTEXT }) + '"'
        : '';
      html += '<div class="jp-ex"' + report + '>' + body + '</div>';
    });
    // Owner 05/11: a collapsed "Ví dụ" looked empty; the first time an item is shown its examples are open.
    return html ? '<details class="jp-study-examples"' + (card.kind === 'NEW' ? ' open' : '') + '><summary>Ví dụ ('
      + list(card.examples).filter(Boolean).length + ')</summary>' + html + '</details>' : '';
  }

  function mnemonicHtml(card) {
    if (!has(card.mnemonic)) return '';
    return '<details' + (card.mnemonicAutoOpen ? ' open' : '') + ' class="jp-mnemonic"><summary>Mẹo nhớ</summary>'
      + '<p>' + esc(card.mnemonic) + '</p></details>';
  }

  function wordListHtml(words, title, cls) {
    var items = list(words).filter(function (w) { return w && has(w.expression); });
    if (!items.length) return '';
    return '<details class="' + cls + '"><summary>' + esc(title) + '</summary><ul>'
      + items.map(function (w) {
        return '<li><span class="jp-ja">' + esc(w.expression) + '</span>'
          + (has(w.reading) ? ' <span class="jp-study-muted">' + esc(w.reading) + '</span>' : '')
          + (has(w.meaning) ? ' — ' + esc(w.meaning) : '')
          + (w.learned ? ' <span class="jp-ok" aria-label="Đã học">' + icon('circle-check') + '</span>' : '') + '</li>';
      }).join('') + '</ul></details>';
  }

  function toolsHtml(card, display) {
    var html = '';
    if (has(card.audioUrl)) {
      html += '<button type="button" class="jp-study-icon" data-jp-audio="' + esc(card.audioUrl)
        + '" aria-label="Nghe phát âm">' + icon('volume-2') + '</button>';
    }
    // F196 (owner 15/11): save / unsave VOCAB & KANJI in the notebook from the card corner (grammar has no notebook)
    if (has(card.code) && (card.itemType === 'VOCAB' || card.itemType === 'KANJI') && !isCheck(card)) {
      var saved = !!card.notebook;
      html += '<button type="button" class="jp-study-icon jp-save-btn--inline' + (saved ? ' is-saved' : '') + '" data-jp-save'
        + ' aria-pressed="' + (saved ? 'true' : 'false') + '" aria-label="Lưu vào sổ tay điểm yếu"'
        + ' title="' + (saved ? 'Đã lưu trong sổ tay · bấm để bỏ' : 'Lưu vào sổ tay điểm yếu') + '">'
        + '<svg viewBox="0 0 20 20" width="18" height="18" aria-hidden="true"><path d="M5.5 3.5h9v13l-4.5-3.2-4.5 3.2z" '
        + 'stroke="currentColor" stroke-width="1.7" stroke-linejoin="round" fill="' + (saved ? 'currentColor' : 'none') + '"/></svg></button>';
    }
    if (card.itemType === 'VOCAB' || card.itemType === 'KANJI') {
      var kanji = /[㐀-鿿々ヶ]/;
      var hasKanji = kanji.test(card.expression || '') || kanji.test(card.kanji || '') || kanji.test(JSON.stringify(card.examples || []));
      html += D().controlsHtml(display, { furigana: hasKanji });
    }
    return '<div class="jp-study-tools">' + html + '</div>';
  }

  /**
   * Owner 05/11: "N1 か N2" read like JLPT levels. Placeholders become word-type tags (N1 → Danh từ 1, V → Động từ…),
   * the pattern's own kana stay as they are, joined by "+" under the label Cấu trúc.
   */
  var SLOT = [[/^N(\d?)$/, 'Danh từ'], [/^V(?:る|ます|て|た|ない)?(\d?)$/, 'Động từ'], [/^Aい(\d?)$/, 'Tính từ い'],
    [/^Aな(\d?)$/, 'Tính từ な'], [/^A(\d?)$/, 'Tính từ'], [/^S(\d?)$/, 'Câu']];
  function slotLabel(p) {
    for (var i = 0; i < SLOT.length; i++) {
      var m = SLOT[i][0].exec(p);
      if (m) return SLOT[i][1] + (m[1] ? ' ' + m[1] : '');
    }
    return null;
  }
  function chipsHtml(text) {
    if (!has(text)) return '';
    var parts = String(text).split(/\s*\+\s*|\s+/).filter(has);
    return '<div class="jp-study-formula"><span class="jp-study-label">Cấu trúc</span><div class="jp-study-chips">'
      + parts.map(function (p) {
        var slot = slotLabel(p);
        return slot ? '<span class="jp-chip jp-chip--slot">' + esc(slot) + '</span>'
          : '<span class="jp-chip jp-chip--ja jp-ja">' + esc(p) + '</span>';
      }).join('<span class="jp-study-plus" aria-hidden="true">+</span>') + '</div></div>';
  }

  function icon(name) {
    return root && root.JpathNav && root.JpathNav.iconHtml ? root.JpathNav.iconHtml(name)
      : '<svg class="jp-i" aria-hidden="true"><use href="/images/icons/jpath-icons.svg#i-' + name + '"></use></svg>';
  }

  function kanjiReadingsHtml(k, strokeCount) {
    var onList = list(k.readingsOn).filter(has);
    var kunList = list(k.readingsKun).filter(has);
    var levels = list(k.levelReadings);
    var groups = [];
    if (onList.length) {
      groups.push('<span class="jp-study-reading-group"><span class="jp-study-reading-tag">On</span><span class="jp-ja">'
        + onList.map(function (r) { return F().kanjiReadingHtml(r, levels); }).join('、') + '</span></span>');
    }
    if (kunList.length) {
      groups.push('<span class="jp-study-reading-group"><span class="jp-study-reading-tag">Kun</span><span class="jp-ja">'
        + kunList.map(function (r) { return F().kanjiReadingHtml(r, levels); }).join('、') + '</span></span>');
    }
    if (strokeCount !== null && strokeCount !== undefined && !isNaN(Number(strokeCount))) {
      groups.push('<span class="jp-study-strokes">' + esc(Number(strokeCount)) + ' nét</span>');
    }
    return groups.length ? '<div class="jp-study-readings">' + groups.join('') + '</div>' : '';
  }

  function headChips(card, flippedOrNew) {
    var html = '';
    if (card.notebook && card.kind !== 'NEW') html += '<span class="jp-study-flag jp-study-flag--notebook">Sổ tay Lộ trình học</span>';
    if (card.hard && flippedOrNew) html += '<span class="jp-study-flag jp-study-flag--hard">Khó nhớ</span>';
    return html ? '<div class="jp-study-flags">' + html + '</div>' : '';
  }

  function extrasWrap(html, forceContainer) {
    if (!html && !forceContainer) return '';
    return '<div class="jp-study-extras">' + (html || '') + '</div>';
  }

  function vocabBody(card, flipped) {
    var word = line('jp-study-word jp-ja', esc(card.expression));
    var reading = line('jp-study-reading jp-ja', esc(card.reading));
    var romaji = has(card.romaji) ? '<div class="jp-romaji">' + esc(card.romaji) + '</div>' : '';
    var meaning = line('jp-study-meaning', esc(card.meaning));
    if (card.kind === 'RETYPE') return '<div class="jp-study-core">' + word + meaning + '</div>';
    if (!flipped) {
      var topicFront = card.kind === 'NEW' && has(card.topic)
        ? '<div class="jp-study-label">Chủ đề · ' + esc(card.topic) + '</div>' : '';
      return '<div class="jp-study-core">' + topicFront + word + '</div>';
    }
    if (card.kind === 'NEW') {
      var html = '';
      if (has(card.meaning)) html += '<div class="jp-study-label">Ý nghĩa</div>' + meaning;
      if (has(card.topic)) html += '<div class="jp-study-label">Chủ đề · ' + esc(card.topic) + '</div>';
      return '<div class="jp-study-core">' + html + word + reading + romaji + '</div>'
        + extrasWrap(examplesHtml(card) + mnemonicHtml(card), true);
    }
    var conf = card.hard ? wordListHtml(card.confusables, 'Dễ nhầm với', 'jp-study-confusables') : '';
    return '<div class="jp-study-core">' + word + reading + romaji + meaning + '</div>'
      + extrasWrap(examplesHtml(card) + mnemonicHtml(card) + conf, true);
  }

  function kanjiBody(card, flipped) {
    var k = card.kanji || {};
    var glyph = line('jp-study-glyph jp-kanji', esc(card.expression));
    if (!flipped) return '<div class="jp-study-core">' + glyph + '</div>';
    var html = glyph;
    if (has(k.hanViet)) html += '<div class="jp-study-hanviet">' + esc(String(k.hanViet).toUpperCase()) + '</div>';
    html += line('jp-study-meaning', esc(card.meaning));
    html += kanjiReadingsHtml(k, k.strokeCount);
    var extras = wordListHtml(card.compounds, 'Từ ghép', 'jp-study-compounds')
      + examplesHtml(card) + mnemonicHtml(card)
      + (card.hard ? wordListHtml(card.confusables, 'Dễ nhầm với', 'jp-study-confusables') : '');
    return '<div class="jp-study-core">' + html + '</div>' + extrasWrap(extras, true);
  }

  /* owner 18/12: a grammar card of its own: coloured formula parts, usage as short points, a Lưu ý box,
     examples always open with the pattern's own kana tinted in the colour of its formula part */
  // owner 18/12: every formula part shows its slot type (V-て = Động từ thể て, N, Aい/Aな, O…) apart from its fixed kana
  var SLOT_NAME = { V: 'Động từ', N: 'Danh từ', O: 'Tân ngữ', S: 'Câu', 'Aい': 'Tính từ い', 'Aな': 'Tính từ な', A: 'Tính từ' };
  var FORM_NAME = { 'て': 'thể て', 'た': 'thể た', 'ない': 'thể ない', 'ます': 'thể ます', 'る': 'thể từ điển', 'ば': 'thể ば',
    'よう': 'thể ý chí', 'たい': 'thể たい' };
  var UNIT = /^(V|N|O|S|A-?い|A-?な|A)(\d?)(?:-(ない|ます|よう|たい|て|た|る|ば))?/;
  function splitTop(text) {
    var out = [], depth = 0, cur = '';
    String(text || '').split('').forEach(function (ch) {
      if (ch === '(' || ch === '（') depth++;
      if (ch === ')' || ch === '）') depth = Math.max(0, depth - 1);
      if (ch === '+' && depth === 0) { out.push(cur); cur = ''; } else cur += ch;
    });
    out.push(cur);
    return out.map(function (t) { return t.trim(); }).filter(has);
  }
  // owner 18/12: every fixed Japanese piece gets a word-type note too (trợ từ, trạng từ, đuôi…), like furigana
  var KANA_TYPE = [
    [/^(は|が|を|に|で|と|も|か|の|へ|や|まで|から|より|ほど|さえ|ばかり|など|だけ|しか|こそ|でも|なら|って|ね|よ|わ|ぞ|ぜ|な|かな|かしら|ずつ|くらい|ぐらい|ごろ|ころ|として|について|にとって|によって|において|に対して|によると|をもって)$/, 'Trợ từ'],
    [/^(まだ|もう|あまり|ぜんぜん|全然|とても|もし|もしも|たぶん|きっと|ちょうど|すこし|少し|ずっと|よく|また|まるで|たとえ|いくら|どんなに|せっかく|どうも|どうか|ぜひ|必ず|かならず|決して|けっして|なかなか|さっぱり|めったに|ほとんど|一度も|いちども|少しも|すこしも|ちっとも|あまりにも|あまりに|もっと|一番|いちばん|まさか|やはり|やっぱり|さすが|とうとう|ついに|やっと|すでに|いよいよ)$/, 'Trạng từ'],
    [/^(のに|ので|から|けど|けれど|けれども|が|し|ても|でも|ながら|たり|たら|ば|と|なら|のに対して|それに|しかし|だから|それで)$/, 'Liên từ'],
    [/^(ない|た|ます|です|だ|でした|ました|ません|ませんでした|なかった|らしい|ようだ|みたいだ|そうだ|べきだ|はずだ|つもり|ところ|ことだ|ものだ|わけだ|わけではない|かもしれない|でしょう|だろう|ください|なさい|たい|たがる|いる|ある|おく|しまう|みる|くる|いく|あげる|くれる|もらう|いません|ています|てある|られる|れる|させる|せる)$/, 'Trợ động từ'],
    [/^(お|ご)$/, 'Tiền tố'],
    [/^(普通形|ふつうけい)$/, 'Thể thường']
  ];
  var LATIN = /[A-Za-zÀ-ỹ]/;
  function kanaType(ja) {
    var t = String(ja).replace(/^[〜~\-]/, '').replace(/[)）]$/, '');
    if (/^(意向形)$/.test(t)) return 'Thể ý chí';
    if (/^(しまい|い|あり|おき|み|き|いき|あげ|くれ|もらい|しまっ|ちゃい|じゃい)(ます|ました|ません|ませんでした|た)$/.test(t)) return 'Trợ động từ';
    if (/^(辞書形)$/.test(t)) return 'Thể từ điển';
    for (var i = 0; i < KANA_TYPE.length; i++) if (KANA_TYPE[i][0].test(t)) return KANA_TYPE[i][1];
    if (/^[ぁ-ゖ]{1,2}$/.test(t) || /^-/.test(String(ja))) return 'Đuôi chia';
    if (/(ない|ます|です|だ|た|ければ|すぎる|くなる)$/.test(t) && t.length <= 4) return 'Đuôi chia';
    return 'Mẫu cố định';
  }
  function parseUnitText(text) {
    var rest = String(text).trim(), units = [];
    for (;;) {
      var m = UNIT.exec(rest);
      if (!m) break;
      var code = m[1].replace('-', '');
      units.push({ code: m[0], label: SLOT_NAME[code] + (m[2] ? ' ' + m[2] : '') + (m[3] ? ' ' + FORM_NAME[m[3]] : '') });
      rest = rest.slice(m[0].length);
      var sep = /^\s*[\/・]\s*/.exec(rest);
      if (sep && UNIT.test(rest.slice(sep[0].length))) { rest = rest.slice(sep[0].length); continue; }
      break;
    }
    return { units: units, rest: rest };
  }
  function parsePart(part) {
    var u = parseUnitText(part), rest = u.rest, note = '';
    var nm = /^\s*[(（]([^)）]*)[)）]/.exec(rest);
    if (nm) { note = nm[1].trim(); rest = rest.slice(nm[0].length); }
    rest = rest.replace(/^\s*[\/・]\s*/, '').trim();
    var tail = /\s*[(（]([^)）]*)[)）]\s*$/.exec(rest);
    if (tail && /[ぁ-ゖァ-ヺ一-龯]/.test(rest.slice(0, tail.index))) {
      note = (note ? note + ' ' : '') + tail[1].trim(); rest = rest.slice(0, tail.index).trim();
    }
    var ja = '', plain = '';
    if (rest) {
      if (/^(普通形|ふつうけい)$/.test(rest)) plain = 'Thể thường';
      else if (LATIN.test(rest)) { if (u.units.length) note = (note ? note + ' ' : '') + rest; else plain = rest; }
      else if (/[ぁ-ゖァ-ヺー一-龯〜]/.test(rest)) ja = rest;
      else if (!u.units.length) plain = rest;
    }
    return { units: u.units, note: note, ja: ja, plain: plain };
  }
  function partAlternatives(part) {
    // "V/A-い (thể thường) / A-な・N + な" → each alternative is shown on its own, joined by "/"
    var alts = String(part).split(/\s+[\/／]\s+/).map(function (x) { return x.trim(); }).filter(has);
    return alts.length ? alts : [String(part)];
  }
  function grammarParts(text) {
    var out = [];
    splitTop(text).forEach(function (p) {
      partAlternatives(p).forEach(function (alt) {
        var ja = parsePart(alt).ja.match(/[ぁ-ゖァ-ヺー]+/g);
        if (ja) out.push(ja.join(''));
      });
    });
    return out;
  }
  function slotHtml(label, chip) {
    return '<span class="jp-slot"><span class="jp-slot__lbl">' + esc(label) + '</span>' + chip + '</span>';
  }
  function grammarChipsHtml(text) {
    if (!has(text)) return '';
    var n = 0, chips = [];
    splitTop(text).forEach(function (p) {
      var group = [];
      partAlternatives(p).forEach(function (alt) {
        var r = parsePart(alt), html = '';
        var note = r.note ? ' · ' + r.note : '';
        if (r.units.length) {
          html += slotHtml(r.units.map(function (u) { return u.label; }).join(' / ') + note,
            '<span class="jp-chip jp-chip--slot"><b class="jp-slot__code">' + esc(r.units.map(function (u) { return u.code; }).join(' / ')) + '</b></span>');
          note = '';
        } else if (r.plain) {
          html += slotHtml('Phần thay vào' + note, '<span class="jp-chip jp-chip--slot"><b class="jp-slot__code">' + esc(r.plain) + '</b></span>');
          note = '';
        }
        if (r.ja) {
          n += 1;
          html += slotHtml(kanaType(r.ja) + note, '<span class="jp-chip jp-chip--ja jp-ja jp-gr-c' + (((n - 1) % 3) + 1) + '">' + esc(r.ja) + '</span>');
        }
        if (html) group.push(html);
      });
      if (group.length) chips.push(group.join('<span class="jp-study-or" aria-label="hoặc">/</span>'));
    });
    return '<div class="jp-study-formula jp-gr-formula"><div class="jp-study-chips">'
      + chips.join('<span class="jp-study-plus" aria-hidden="true">+</span>') + '</div></div>';
  }
  function tintPattern(html, parts) {
    if (!parts.length) return html;
    return String(html).split(/(<[^>]+>)/).map(function (seg) {
      if (!seg || seg.charAt(0) === '<') return seg;
      parts.forEach(function (k, i) {
        if (k.length < 2) return;
        seg = seg.split(k).join('\u0000' + i + '\u0001' + k + '\u0002');
      });
      return seg.replace(/\u0000(\d+)\u0001([^\u0002]*)\u0002/g, function (m, i, k) {
        return '<mark class="jp-gr-mark jp-gr-c' + ((Number(i) % 3) + 1) + '">' + k + '</mark>';
      });
    }).join('');
  }
  function usagePoints(text) {
    if (!has(text)) return '';
    var pts = String(text).split(/(?<=[.。])\s+/).map(function (t) { return t.trim(); }).filter(has);
    if (pts.length < 2) return '<p class="jp-gr-usage">' + esc(text) + '</p>';
    return '<ul class="jp-gr-usage">' + pts.map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') + '</ul>';
  }
  function grammarBody(card) {
    var g = card.grammar || {};
    var html = line('jp-study-word jp-ja', esc(has(g.pattern) ? g.pattern : card.expression));
    html += line('jp-study-meaning', esc(card.meaning));
    html += grammarChipsHtml(g.formation);
    var core = '<div class="jp-study-core jp-gr">' + html + usagePoints(g.usage)
      + (has(g.nuance) ? '<aside class="jp-gr-note"><span class="jp-gr-note__tag">Lưu ý</span><p>' + esc(g.nuance) + '</p></aside>' : '')
      + '</div>';
    var parts = grammarParts(g.formation);
    var ex = '';
    list(card.examples).forEach(function (e) {
      if (!e) return;
      var body = F().exampleHtml(e);
      if (!body) return;
      var report = has(e.code)
        ? ' data-jpath-report="' + attrJson({ targetType: 'EXAMPLE', targetCode: e.code, pageContext: PAGE_CONTEXT }) + '"' : '';
      ex += '<div class="jp-ex"' + report + '>' + tintPattern(body, parts) + '</div>';
    });
    var aiData = attrJson({ code: card.code, pattern: has(g.pattern) ? g.pattern : card.expression, meaning: card.meaning || '',
      formation: g.formation || '', level: card.level || '',
      existing: list(card.examples).filter(Boolean).map(function (e) { return e.ja; }).filter(has) });
    var aiHtml = isCheck(card) ? '' : '<div class="jp-gr-ai" data-jp-gr-ai="' + aiData + '"><div class="jp-gr-ai__list"></div>'
      + '<button type="button" class="jp-btn jp-gr-ai__btn" data-jp-gr-ai-btn><svg viewBox="0 0 20 20" width="16" height="16" aria-hidden="true">'
      + '<path d="M10 2l1.8 5.2L17 9l-5.2 1.8L10 16l-1.8-5.2L3 9l5.2-1.8L10 2z" fill="currentColor"/></svg>'
      + '<span>Thêm ví dụ &amp; mẹo từ AI</span></button><p class="jp-gr-ai__note" role="status"></p></div>';
    var exHtml = (ex || aiHtml) ? '<section class="jp-gr-examples"><h3 class="jp-study-label">Ví dụ</h3>' + ex + aiHtml + '</section>' : '';
    return core + extrasWrap(exHtml + mnemonicHtml(card), true);
  }

  // owner 18/12: "Thêm ví dụ từ AI" on the grammar card; same turns and CP as AI giải thích
  function grammarAiClick(btn) {
    var box = btn.closest('[data-jp-gr-ai]');
    if (!box || btn.disabled || !root.JpathApi) return;
    var data = {};
    try { data = JSON.parse(box.getAttribute('data-jp-gr-ai')); } catch (e) { return; }
    var note = box.querySelector('.jp-gr-ai__note');
    btn.disabled = true; btn.setAttribute('aria-busy', 'true');
    note.textContent = 'AI đang viết ví dụ…';
    Promise.resolve(root.JpathApi.send('POST', '/api/learning/ai-explain/grammar-examples', data)).then(function (res) {
      var exs = (res && res.examples) || [];
      var parts = grammarParts(data.formation);
      box.querySelector('.jp-gr-ai__list').insertAdjacentHTML('beforeend', exs.map(function (e) {
        return '<div class="jp-ex jp-ex--ai"><span class="jp-gr-ai__tag">AI</span>'
          + tintPattern('<div class="jp-ex-ja jp-ja">' + esc(e.ja) + '</div>', parts)
          + (has(e.reading) ? '<div class="jp-ex-reading jp-ja">' + esc(e.reading) + '</div>' : '')
          + '<div class="jp-ex-vi">' + esc(e.vi) + '</div></div>';
      }).join(''));
      if (res && res.tipVi) {
        box.querySelector('.jp-gr-ai__list').insertAdjacentHTML('beforeend', '<aside class="jp-gr-tip"><span class="jp-gr-tip__tag">Mẹo</span><p>'
          + esc(res.tipVi) + '</p></aside>');
      }
      note.textContent = (res && res.chargeNote) || '';
      btn.hidden = true;
    }, function (err) {
      btn.disabled = false; btn.removeAttribute('aria-busy');
      note.textContent = (err && err.message) || 'Chưa tạo được ví dụ, thử lại sau nhé.';
    });
  }
  if (root && root.document && typeof module === 'undefined') {
    root.document.addEventListener('click', function (ev) {
      var b = ev.target && ev.target.closest && ev.target.closest('[data-jp-gr-ai-btn]');
      if (b) grammarAiClick(b);
    });
  }

  function kanaBody(card, flipped) {
    var k = card.kana || {};
    var glyph = line('jp-study-glyph jp-kanji', esc(has(k.kana) ? k.kana : card.expression));
    if (!flipped) return '<div class="jp-study-core">' + glyph + '</div>';
    var romaji = has(k.romaji) ? k.romaji : card.romaji;
    return '<div class="jp-study-core">' + glyph + line('jp-study-reading', esc(romaji)) + '</div>'
      + extrasWrap(mnemonicHtml(card));
  }

  function retypeHtml(state) {
    var r = state && state.retype;
    var answered = !!r;
    var html = '<form class="jp-retype" data-jp-retype>'
      + '<input class="jp-input jp-ja" type="text" name="typed" autocomplete="off" autocapitalize="off" spellcheck="false"'
      + ' lang="ja" aria-label="Gõ cách đọc"' + (answered ? ' disabled' : '') + ' value="' + esc(r && r.typed) + '">'
      + '<button type="submit" class="jp-btn jp-btn--primary jp-btn--check"' + (answered ? ' disabled' : '') + '>Kiểm tra</button>'
      + '</form><p class="jp-retype-msg' + (r && r.verdict ? ' jp-retype-msg--' + esc(r.verdict) : '')
      + '" role="status" aria-live="polite">' + esc(r && r.message) + '</p>';
    return html;
  }

  function cardHtml(card, display, flipped, state) {
    if (!card) return '';
    if (isCheck(card)) {
      return '<div class="jp-study-card jp-study-card--check"><p class="jp-study-muted" role="status">Đang mở bài kiểm tra…</p></div>';
    }
    var type = card.itemType;
    var flippable = isFlippable(card);
    var isFlipped = !!flipped;
    var everFlipped = !!(isFlipped || (state && state.flippedOnce));
    var flipCount = state && typeof state.flipCount === 'number' ? state.flipCount : (isFlipped ? 1 : 0);
    var body;
    if (type === 'KANJI') body = kanjiBody(card, isFlipped);
    else if (type === 'GRAMMAR') body = grammarBody(card);
    else if (type === 'KANA') {
      body = kanaBody(card, isFlipped);
      // QA 17/12 #7: remember the row just reviewed so finishing returns to its part of the kana page
      try { if (has(card.code) && root && root.sessionStorage) root.sessionStorage.setItem('jpath-kana-last', String(card.code)); } catch (e) { /* storage off */ }
    }
    else body = vocabBody(card, isFlipped);
    if (card.kind === 'RETYPE') body += retypeHtml(state);
    var attrs = ' data-jp-code="' + esc(card.code) + '"';
    if (flippable) {
      attrs += ' data-jp-flippable="true" data-flip-state="' + (isFlipped ? 'back' : 'front') + '"';
      if (flipCount > 0 && (!state || state.justFlipped !== false)) {
        attrs += ' data-flip-anim="' + (isFlipped ? 'to-back' : 'to-front') + '"';
      }
    }
    if (has(card.code) && has(type)) {
      attrs += ' data-jpath-report="' + attrJson({ targetType: type, targetCode: card.code, pageContext: PAGE_CONTEXT }) + '"';
      if (type === 'KANJI') attrs += ' data-jpath-writing="' + attrJson({ itemType: type, code: card.code }) + '"';
    }
    // F64 (owner 11/11): "Đã biết" on every fresh new card of Từ vựng, Kanji and Ngữ pháp (server rejects repeat=true)
    var SKIP_ASK = { VOCAB: 'Đã biết từ này?', KANJI: 'Đã biết chữ này?', GRAMMAR: 'Đã biết mẫu này?' };
    var skip = card.kind === 'NEW' && !card.repeat && SKIP_ASK[type]
      ? '<p class="jp-study-skip">' + SKIP_ASK[type] + ' <button type="button" class="jp-link-btn" data-jp-skip>Bỏ qua (kiểm 1 câu)</button></p>'
      : '';
    var kindCls = esc(String(card.kind || '').toLowerCase());
    var stateCls = flippable ? (isFlipped ? ' jp-study-card--flipped' : ' jp-study-card--front') : '';
    var typeCls = has(type) ? ' jp-study-card--type-' + esc(String(type).toLowerCase()) : '';
    var backWhat = type === 'KANA' ? 'cách đọc' : 'nghĩa';
    var faceTag = flippable
      ? (isFlipped
        ? '<span class="jp-study-face-tag jp-study-face-tag--back" data-label="Mặt sau" aria-hidden="true"></span>'
        : '<span class="jp-study-face-tag jp-study-face-tag--front" data-label="Mặt trước · lật xem ' + backWhat + '" aria-hidden="true"></span>')
      : '';
    var flipCue = '';
    var mImg = '/images/mascots/fox/kitsu-thinking-30.webp';
    var mMood = 'think';
    var rt = state && state.retype;
    if (card.kind === 'RETYPE') {
      if (rt && (rt.verdict === 'EXACT' || rt.verdict === 'MINOR')) {
        mImg = '/images/mascots/fox/kitsu-cheer-30.webp'; mMood = 'ok';
      } else if (rt && rt.verdict === 'WRONG') {
        mImg = '/images/mascots/fox/kitsu-confused-30.webp'; mMood = 'bad';
      }
    } else if (card.kind === 'NEW') {
      mImg = !flippable || isFlipped ? '/images/mascots/fox/kitsu-cheer-30.webp' : '/images/mascots/fox/kitsu-encouraging.webp';
      mMood = !flippable || isFlipped ? 'flip' : 'encourage';
    } else if (isFlipped) {
      mImg = '/images/mascots/fox/kitsu-cheer-30.webp'; mMood = 'flip';
    }
    var mascot = '<div class="jp-study-mascot jp-study-mascot--' + mMood + '" aria-hidden="true">'
      + '<img class="jp-study-mascot__img" src="' + mImg + '" alt="" width="76" height="76" loading="eager"></div>';
    return '<article class="jp-study-card jp-study-card--' + kindCls + stateCls + typeCls + '"' + attrs + '>'
      + '<div class="jp-study-card__top">' + mascot + headChips(card, everFlipped) + toolsHtml(card, display) + '</div>'
      + '<div class="jp-study-face">' + faceTag + body + flipCue + '</div>'
      + '</article>' + skip;
  }

  // ---- buttons --------------------------------------------------------------------------------------------

  function hint(text) { return '<span class="jp-key-hint">' + esc(text) + '</span>'; }

  function rateButton(rating, index, interval) {
    return '<button type="button" class="jp-rate jp-rate--' + rating.toLowerCase() + '" data-jp-rate="' + rating + '">'
      + '<span class="jp-rate__label">' + esc(RATING_LABEL[rating]) + '</span>'
      + (interval !== null ? '<span class="jp-rate__ivl">' + esc(interval) + '</span>' : '')
      + hint('phím ' + (index + 1)) + '</button>';
  }

  function bar(cls, inner) { return '<div class="jp-rate-bar ' + cls + '">' + inner + '</div>'; }

  /**
   * Owner 01/12: the day's grammar patterns read like a book. {seen, ahead} → "Trang i/n", Trang trước / Trang sau;
   * the last page says "Làm bài kiểm tra". `at` = index of a page already read that is open again (null = current).
   */
  function grammarRun(cards) {
    var n = 0;
    var list = Array.isArray(cards) ? cards : [];
    while (n < list.length && list[n] && list[n].itemType === 'GRAMMAR' && list[n].kind === 'NEW') n++;
    return n;
  }

  // owner 18/12: grammar pager speaks of patterns (Mẫu trước / Mẫu tiếp theo) with a dot per pattern
  function bookNavHtml(seen, ahead, at) {
    var total = seen + ahead;
    var page = at == null ? seen + 1 : at + 1;
    var last = at == null && ahead <= 1;
    var dots = '';
    for (var i = 1; i <= total; i++) {
      dots += '<span class="jp-book-dot' + (i < page ? ' is-done' : i === page ? ' is-now' : '') + '"></span>';
    }
    var prev = '<button type="button" class="jp-btn jp-book-btn" data-jp-book-prev' + (page <= 1 ? ' disabled' : '') + '>Mẫu trước</button>';
    var next = '<button type="button" class="jp-btn jp-btn--primary jp-book-btn" data-jp-book-next>'
      + (last ? 'Làm bài kiểm tra' : 'Mẫu tiếp theo') + '</button>';
    return '<div class="jp-book-nav" role="group" aria-label="Chuyển mẫu ngữ pháp">' + prev
      + '<span class="jp-book-nav__page" aria-live="polite"><span class="jp-book-dots" aria-hidden="true">' + dots + '</span>'
      + '<span class="jp-book-nav__txt">Mẫu ' + page + '/' + total + '</span></span>' + next + '</div>';
  }

  function nextButton() {
    return bar('jp-rate-bar--next', '<button type="button" class="jp-rate jp-rate--next" data-jp-next>'
      + '<span class="jp-rate__label">Tiếp</span>' + hint('phím Enter') + '</button>');
  }

  function flipButtonHtml(flipped) {
    var label = flipped ? 'Xem mặt trước (Space)' : 'Lật thẻ (Space)';
    var ico = '<svg class="jp-i jp-i--morph-flip" viewBox="0 0 20 20" width="16" height="16" fill="none" aria-hidden="true">'
      + '<path d="M4 10a6 6 0 0 1 10.2-4.2L16 7.5M16 4v3.5h-3.5M16 10a6 6 0 0 1-10.2 4.2L4 12.5M4 16v-3.5h3.5" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"/></svg>';
    return '<button type="button" class="jp-rate jp-rate--flip" data-jp-flip>'
      + ico + '<span class="jp-rate__label">' + esc(label) + '</span></button>';
  }

  // owner 23/11: a new card has 2 buttons, a review card 4 — one line says why
  var RATE_NOTE = Object.freeze({
    NEW: 'Mục mới: chọn Nhớ rồi hoặc Chưa nhớ. Chưa nhớ sẽ được hỏi lại cuối lượt.',
    REVIEW: 'Thẻ ôn: chọn mức nhớ của bạn. Số ngày dưới mỗi nút là lúc thẻ quay lại.' });

  function rateNote(text) { return '<p class="jp-rate-note">' + esc(text) + '</p>'; }

  function ratingButtonsHtml(card, flipped, state) {
    if (!card || isCheck(card)) return '';
    if (card.kind === 'RETYPE') return state && state.retype && state.retype.done ? nextButton() : '';
    if (card.itemType === 'GRAMMAR') return nextButton();
    var everFlipped = !!(flipped || (state && state.flippedOnce));
    if (!everFlipped) {
      return bar('jp-rate-bar--flip', flipButtonHtml(false));
    }
    if (card.kind === 'NEW') {
      return '<div class="jp-rate-stack">' + bar('jp-rate-bar--two', RATINGS.NEW.map(function (r, i) { return rateButton(r, i, null); }).join(''))
        + rateNote(RATE_NOTE.NEW) + '</div>';
    }
    var days = card.intervalDays || {};
    return '<div class="jp-rate-stack">' + bar('jp-rate-bar--four', RATINGS.REVIEW.map(function (r, i) {
      return rateButton(r, i, intervalLabel(r, days[r]));
    }).join('')) + rateNote(RATE_NOTE.REVIEW) + '</div>';
  }

  // ---- step bar -------------------------------------------------------------------------------------------

  /** Owner 23/11: same words as the path page ("còn khoảng 24 phút"). */
  function minutesText(minutes) {
    return minutes > 0 ? 'còn khoảng ' + minutes + ' phút' : 'sắp xong';
  }

  function stepsHtml(steps, minutesLeft, tab) {
    var items = list(steps).filter(function (s) { return s && STEP_LABEL[s.key]; });
    var done = 0;
    var total = 0;
    var parts = items.map(function (s, idx) {
      var label = s.key === 'VOCAB' && tab && tab !== 'COMBINED' ? SPLIT_VOCAB_LABEL : STEP_LABEL[s.key];
      var d = Number(s.done) || 0;
      var t = Number(s.total) || 0;
      done += Math.min(d, t);
      total += t;
      var countStr = (s.complete ? (t + '/' + t) : (d + '/' + t)) + (STEP_UNIT[s.key] || ''); // L18b: always "done/total"
      var dotIcon = s.complete
        ? '<svg class="jp-step__check" viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M3.5 8.5L6.5 11.5L12.5 4.5" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round"/></svg>'
        : '';
      var dot = '<span class="jp-step__dot" data-step-num="' + (idx + 1) + '" aria-hidden="true">' + dotIcon + '</span>';
      var sep = idx < items.length - 1
        ? '<span class="jp-step-sep' + (s.complete ? ' jp-step-sep--done' : '') + '" aria-hidden="true"> → </span>'
        : '';
      return '<span class="jp-step' + (s.complete ? ' jp-step--done' : '') + (s.active ? ' jp-step--active' : '') + '"'
        + (s.active ? ' aria-current="step"' : '') + '>' + dot
        + '<span class="jp-step__text"><span class="jp-step__name">' + esc(label) + '</span> <span class="jp-step__count">'
        + esc(countStr) + '</span></span></span>' + sep;
    });
    var pct = total > 0 ? Math.round(done * 100 / total) : 0;
    var minutes = Math.max(0, Math.round(Number(minutesLeft) || 0));
    return '<div class="jp-study-steps"><p class="jp-study-steps__line">'
      + parts.join('')
      + '<span class="jp-study-steps__left"> · ' + minutesText(minutes) + '</span></p>'
      + '<div class="jp-study-progress" role="progressbar" aria-label="Tiến độ lượt học" aria-valuemin="0"'
      + ' aria-valuemax="100" aria-valuenow="' + pct + '"><span style="width:' + pct + '%"></span></div></div>';
  }

  // ---- keys -----------------------------------------------------------------------------------------------

  function keyAction(key, ctx) {
    var c = ctx || {};
    var card = c.card;
    if (!card || isCheck(card) || c.inputFocused || c.modifier) return null;
    if (key === 'f' || key === 'F') return { type: 'TOGGLE_FURIGANA' };
    if (key === 'a' || key === 'A') return has(card.audioUrl) ? { type: 'AUDIO' } : null;
    if (key === 'Enter') {
      if (card.kind === 'RETYPE') return c.retypeDone ? { type: 'SUBMIT' } : null;
      return card.itemType === 'GRAMMAR' ? { type: 'SUBMIT' } : null;
    }
    if (card.itemType === 'GRAMMAR' || card.kind === 'RETYPE') return null;
    if (key === ' ' || key === 'Spacebar') {
      return isFlippable(card) ? { type: 'FLIP' } : null;
    }
    var n = /^[1-4]$/.test(String(key)) ? Number(key) - 1 : -1;
    if (n < 0) return null;
    var everFlipped = !!(c.flipped || c.flippedOnce);
    var choices = !everFlipped ? [] : (card.kind === 'NEW' ? RATINGS.NEW : RATINGS.REVIEW);
    return n < choices.length ? { type: 'RATE', rating: choices[n] } : null;
  }

  // ---- display controls -----------------------------------------------------------------------------------

  function controlPatch(display, control, font) {
    var d = Object.assign({}, display || {});
    var patch = null;
    if (control === 'furigana') {
      d.furiganaHiddenAll = !d.furiganaHiddenAll;
      patch = { furiganaHiddenAll: d.furiganaHiddenAll };
    } else if (control === 'romaji') {
      d.romajiOn = !D().romajiOn(d);
      patch = { romajiOn: d.romajiOn };
    } else if (control === 'font' && (font === 'S' || font === 'M' || font === 'L')) {
      d.fontSize = font;
      patch = { fontSize: font };
    }
    return { display: d, patch: patch };
  }

  function bindControls(el, options) {
    var o = options || {};
    var state = { display: Object.assign({}, o.display || {}) };
    el.addEventListener('click', function (ev) {
      var t = ev && ev.target;
      var btn = t && typeof t.closest === 'function' ? t.closest('[data-jp-control]') : null;
      if (!btn) return;
      var r = controlPatch(state.display, btn.getAttribute('data-jp-control'), btn.getAttribute('data-jp-font'));
      if (!r.patch) return;
      state.display = r.display;
      if (o.saver) o.saver.save(r.patch);
      if (typeof o.onChange === 'function') o.onChange(Object.assign({}, state.display));
    });
    return {
      get: function () { return Object.assign({}, state.display); },
      set: function (d) { state.display = Object.assign({}, d || {}); }
    };
  }

  // ---- flow (pure) ----------------------------------------------------------------------------------------

  var DONE_URL = '/learning?view=jlpt&mode=today&saved=1'; // owner 05/11: no summary page
  var MAX_REPEATS = 2;
  var DAY_TABS = { VOCAB: true, KANJI: true, GRAMMAR: true, KANA: true, SKILL: true };
  var STEP_TAB = { VOCAB: 'VOCAB', KANJI: 'KANJI', GRAMMAR: 'GRAMMAR', KANA: 'KANA', SKILL_QUIZ: 'SKILL' };
  var OFFLINE_TEXT = 'Mất mạng — tiến độ được giữ tạm trên máy này và sẽ gửi khi có mạng.';
  var NEED_NETWORK_TEXT = 'Cần có mạng để học tiếp.';
  var CHECK_NEEDS_NETWORK_TEXT = 'Cần có mạng để làm micro-check.';
  var SWIPE_HINT_TEXT = 'Vuốt phải = Nhớ rồi · Vuốt trái = Chưa nhớ';

  // L20: back to the tab just studied (the path page otherwise opens Chữ cái while kana is unfinished)
  var DONE_TAB = { KANA: '/learning/jlpt/kana', SKILL: '/learning/jlpt/skills' };
  // QA 17/12 #7: remember the kana part of this session on load, before the page may forward to its check;
  // the check page reads it back (jpath-check.js nextHref) so "Xong lượt học" returns to that part
  (function rememberKanaPart() {
    try {
      var s = root && root.location && root.location.search || '';
      var sid = /[?&]session=(\d+)/.exec(s), pn = /[?&]part=(\d+)/.exec(s);
      if (sid && pn && root.sessionStorage) root.sessionStorage.setItem('jpath-kana-ret-' + sid[1], '/learning/jlpt/kana?part=' + pn[1]);
    } catch (e) { /* storage off */ }
  })();
  function doneUrl(flow) {
    var t = flow && DONE_TAB[flow.tab];
    if (!(flow && flow.session && flow.session.mode === 'BROWSE' && t)) return DONE_URL;
    // QA 17/12 #7 (owner): a kana row opened from its part returns to that part
    var part = flow.tab === 'KANA' && root && root.location && /[?&]part=(\d+)/.exec(root.location.search || '');
    if (part) return t + '?part=' + part[1];
    var last = null;
    try { last = flow.tab === 'KANA' && root.sessionStorage ? root.sessionStorage.getItem('jpath-kana-last') : null; } catch (e) { last = null; }
    return last ? t + '?item=' + encodeURIComponent(last) : t;
  }

  // L18b: the session view is fetched once; cards answered since then move the step counts and the minutes left
  function liveSteps(session, position, total) {
    var s = session || {};
    var start = Number(s.position) || 0;
    var delta = Math.max(0, (Number(position) || 0) - start);
    var steps = list(s.steps).map(function (st) { return Object.assign({}, st); });
    var rest = delta;
    var activeGiven = false;
    steps.forEach(function (st) {
      var t = Number(st.total) || 0;
      var d = Math.min(t, (Number(st.done) || 0) + rest);
      rest -= d - Math.min(t, Number(st.done) || 0);
      st.done = d;
      st.complete = d >= t;
      st.active = !st.complete && !activeGiven;
      if (st.active) activeGiven = true;
    });
    var all = Number(total) - start;
    var minutes = Number(s.minutesLeft) || 0;
    if (delta > 0 && all > 0) minutes = Math.ceil(minutes * Math.max(0, all - delta) / all);
    return { steps: steps, minutesLeft: minutes };
  }

  /**
   * Owner 23/11: the step bar of the page. flow.session.steps already move with every card answered (bumpSteps), so
   * only the minutes follow the position (liveSteps added the cards a second time: "Ôn 36/37" while 23 were done);
   * the active step is the one of the card shown (a review word never sits under "Chữ cái").
   */
  function viewSteps(flow) {
    var f = flow || {};
    var s = f.session || {};
    var key = cardStepKey(f.cards && f.cards[0]);
    var steps = list(s.steps).map(function (st) { return Object.assign({}, st); });
    if (key && steps.some(function (st) { return st && st.key === key; })) {
      steps.forEach(function (st) { if (st) st.active = st.key === key; });
    }
    return { steps: steps, minutesLeft: liveSteps(s, f.position, f.total).minutesLeft };
  }

  function repeatKey(c) { return c.kind + '|' + c.itemType + '|' + c.code; }

  function initFlow(session) {
    var s = session || {};
    var cards = (s.current ? [s.current] : []).concat(list(s.upcoming)).filter(Boolean);
    var repeats = {};
    cards.forEach(function (c) { if (c.repeat) repeats[repeatKey(c)] = (repeats[repeatKey(c)] || 0) + 1; });
    var position = Number(s.position) || 0;
    var total = Number(s.total);
    return { session: s, sessionId: s.sessionId, tab: s.tab, status: s.status, cards: cards, position: position,
      total: isNaN(total) ? position + cards.length : total, flipped: false, flippedOnce: false, flipCount: 0,
      retype: null, repeats: repeats, lastType: null, deferred: null };
  }

  function withFlow(flow, changes) { return Object.assign({}, flow, changes); }

  function checkTab(flow) {
    if (DAY_TABS[flow.tab]) return flow.tab;
    var steps = list(flow.session && flow.session.steps);
    for (var i = 0; i < steps.length; i++) {
      if (steps[i] && steps[i].active && STEP_TAB[steps[i].key]) return STEP_TAB[steps[i].key];
    }
    return DAY_TABS[flow.lastType] ? flow.lastType : 'VOCAB';
  }

  function stepEffect(flow) {
    var c = flow.cards[0];
    if (!c) return flow.position < flow.total && flow.status !== 'COMPLETED' ? { reload: true } : { navigate: doneUrl(flow) };
    if (!isCheck(c)) return null;
    if (has(c.checkToken)) {
      return { navigate: '/learning/jlpt/check/' + encodeURIComponent(c.checkToken) + '?session=' + flow.sessionId };
    }
    return { issueCheck: { kind: c.checkKind || c.kind, tab: checkTab(flow), sessionId: flow.sessionId } };
  }

  function cardStepKey(c) {
    if (!c) return null;
    if (c.kind === 'SKILL_QUIZ' || c.checkKind === 'SKILL_QUIZ') return 'SKILL_QUIZ';
    if (c.kind === 'REVIEW' || c.kind === 'RETYPE' || c.checkKind === 'GRAMMAR_REVIEW') return 'REVIEW';
    return c.itemType || null;
  }

  function bumpSteps(session, key, dDone, dTotal, nextActiveKey) {
    // KANA counts rows (the server moves it when a row check passes), not the cards of a row
    if (!session || !Array.isArray(session.steps) || !key || key === 'KANA') return session;
    var changed = false;
    var steps = session.steps.map(function (st) {
      if (!st || st.key !== key) return st;
      changed = true;
      var total = Math.max(0, (Number(st.total) || 0) + (dTotal || 0));
      var done = Math.min(total, Math.max(0, (Number(st.done) || 0) + (dDone || 0)));
      var complete = total > 0 && done >= total;
      var active = complete ? false : st.active;
      return Object.assign({}, st, { done: done, total: total, complete: complete, active: !!active });
    });
    if (!changed) return session;
    if (nextActiveKey && nextActiveKey !== key) {
      var prevDone = steps.some(function (st) { return st && st.key === key && st.complete; });
      if (prevDone) {
        steps = steps.map(function (st) {
          return st ? Object.assign({}, st, { active: st.key === nextActiveKey && !st.complete }) : st;
        });
      }
    }
    return Object.assign({}, session, { steps: steps });
  }

  /** Queues a repeat of {@code c} like the server (at most two per item): shown locally only when the window
   *  already reaches the end of the queue, otherwise the next server sync brings it. */
  function withRepeat(flow, c) {
    var key = repeatKey(c);
    var count = flow.repeats[key] || 0;
    if (count >= MAX_REPEATS) return flow;
    var repeats = Object.assign({}, flow.repeats);
    repeats[key] = count + 1;
    var cards = flow.cards.slice();
    var rep = Object.assign({}, c, { repeat: true });
    // F149: same place as the server (JpathQueueBuilder.insertRepeatBeforeCheck) — before the next mini-check of
    // this tab, else at the end; a different place made the next event fail the server's position check
    // a check card carries no tab: it closes the run of cards before it, so its tab is that run's item type
    var checkAt = -1;
    var runType = c.itemType;
    // a review or retype repeat goes to the very end on the server (JpathQueueBuilder.appendRepeat): placing it before
    // a check here moved every later card one place, so the server refused the next ratings (STEP_MISMATCH)
    for (var i = c.kind === 'NEW' ? 1 : cards.length; i < cards.length; i++) {
      var k = cards[i];
      if (!k) continue;
      if (k.kind === 'MICRO_CHECK') {
        if ((k.itemType || runType) === c.itemType) { checkAt = i; break; }
      } else if (k.itemType) {
        runType = k.itemType;
      }
    }
    if (checkAt > 0) cards.splice(checkAt, 0, rep);
    else if (flow.position + cards.length >= flow.total) cards.push(rep);
    var session = bumpSteps(flow.session, cardStepKey(c), 0, 1);
    return withFlow(flow, { session: session, cards: cards, total: flow.total + 1, repeats: repeats });
  }

  function advance(flow) {
    var c = flow.cards[0];
    var cards = flow.cards.slice(1);
    var session = bumpSteps(flow.session, cardStepKey(c), 1, 0, cardStepKey(cards[0]));
    var next = withFlow(flow, { session: session, cards: cards, position: flow.position + 1, flipped: false,
      flippedOnce: false, flipCount: 0, retype: null, lastType: c && c.itemType ? c.itemType : flow.lastType });
    var effect = stepEffect(next);
    return effect ? { flow: next, effect: effect } : { flow: next };
  }

  function makeEvent(flow, c, action, rating, typed, elapsedMs, deps) {
    var ms = Number(elapsedMs);
    return { clientEventId: deps.uuid(), itemType: c.itemType, itemCode: c.code, action: action,
      rating: rating || null, typed: typed === undefined ? null : typed,
      elapsedMs: isNaN(ms) || elapsedMs === null || elapsedMs === undefined ? null : Math.max(0, Math.round(ms)),
      position: flow.position };
  }

  function emit(result, event) { result.event = event; return result; }

  function reduce(flow, action, deps) {
    var a = action || {};
    var c = flow.cards[0];
    switch (a.type) {
      case 'FLIP':
        return isFlippable(c)
          ? { flow: withFlow(flow, { flipped: !flow.flipped, flippedOnce: true, flipCount: (flow.flipCount || 0) + 1 }) }
          : { flow: flow };
      case 'RATE': {
        if (!c || a.code !== c.code || isCheck(c) || c.itemType === 'GRAMMAR' || c.kind === 'RETYPE') return { flow: flow };
        var allowed = c.kind === 'NEW' ? RATINGS.NEW : RATINGS.REVIEW;
        if (allowed.indexOf(a.rating) < 0) return { flow: flow };
        var ev = makeEvent(flow, c, c.kind === 'NEW' ? 'FIRST_RATE' : 'REVIEW_RATE', a.rating, null, a.elapsedMs, deps);
        var f = a.rating === 'FORGOT' ? withRepeat(flow, c) : flow;
        return emit(advance(f), ev);
      }
      case 'NEXT': {
        if (!c) return { flow: flow };
        if (c.kind === 'RETYPE' && flow.retype && flow.retype.done) {
          if (flow.deferred) {
            var synced = initFlow(flow.deferred);
            var eff = stepEffect(synced);
            return eff ? { flow: synced, effect: eff } : { flow: synced };
          }
          return advance(flow);
        }
        if (c.itemType === 'GRAMMAR' && c.kind === 'NEW') {
          return emit(advance(flow), makeEvent(flow, c, 'FIRST_RATE', null, null, a.elapsedMs, deps));
        }
        return { flow: flow };
      }
      case 'RETYPE_SUBMIT': {
        var typed = typeof a.typed === 'string' ? a.typed.trim() : '';
        if (!c || c.kind !== 'RETYPE' || flow.retype || !typed) return { flow: flow };
        var rev = makeEvent(flow, c, 'RETYPE', null, typed, a.elapsedMs, deps);
        return { flow: withFlow(flow, { retype: { code: c.code, typed: typed, eventId: rev.clientEventId, done: true,
          verdict: null, expected: null, message: '' } }), event: rev };
      }
      case 'RETYPE_RESULT': {
        if (!flow.retype || flow.retype.verdict) return { flow: flow };
        var o = a.outcome || null;
        var verdict = o && o.verdict ? o.verdict : null;
        var expected = o && has(o.expected) ? o.expected : null;
        var rf = withFlow(flow, { retype: Object.assign({}, flow.retype, { verdict: verdict, expected: expected,
          message: retypeMessage(verdict, expected) }) });
        if (verdict === 'WRONG' && c && c.kind === 'RETYPE') rf = withRepeat(rf, c);
        return { flow: rf };
      }
      case 'SERVER_SYNC': {
        if (!a.session || Number(a.pending) > 0) return { flow: flow };
        if (flow.retype) return { flow: withFlow(flow, { deferred: a.session }) };
        var nf = initFlow(a.session);
        var cur = nf.cards[0];
        if (c && cur && nf.position === flow.position && cur.code === c.code && cur.kind === c.kind) {
          nf.flipped = flow.flipped;
          nf.flippedOnce = flow.flippedOnce;
          nf.flipCount = flow.flipCount;
        }
        nf.lastType = flow.lastType;
        if (nf.status === 'COMPLETED' || !cur) return { flow: nf, effect: stepEffect(nf) || { navigate: doneUrl(nf) } };
        var se = nf.position !== flow.position ? stepEffect(nf) : null;
        return se ? { flow: nf, effect: se } : { flow: nf };
      }
      case 'DROPPED':
        return { flow: flow, effect: { reload: true } };
      default:
        return { flow: flow };
    }
  }

  // ---- gestures, hints, messages ---------------------------------------------------------------------------

  function classifySwipe(dx, dy, ms) {
    if (Math.abs(dx) < 60 || Math.abs(dy) > 40 || ms > 800) return null;
    return dx > 0 ? 'RIGHT' : 'LEFT';
  }

  function swipeAllowed(ctx) {
    var c = ctx || {};
    if (c.pointerType !== 'touch') return false;
    return !(typeof c.selectionText === 'string' && c.selectionText.trim() !== '');
  }

  function swipeRating(c, gesture) {
    if (!c || c.kind !== 'NEW' || isCheck(c) || c.itemType === 'GRAMMAR') return null;
    if (gesture === 'RIGHT') return 'REMEMBERED';
    if (gesture === 'LEFT') return 'FORGOT';
    return null;
  }

  function newCardEffect(c, display) {
    if (!c || c.kind !== 'NEW' || !has(c.audioUrl) || !(display && display.autoplayAudio)) return null;
    return { play: c.audioUrl };
  }

  function retypeMessage(verdict, expected) {
    if (verdict === 'EXACT') return 'Chính xác!';
    if (verdict === 'MINOR') return 'Gần đúng — chú ý ん, っ và trường âm. Đáp án: ' + (expected || '');
    if (verdict === 'WRONG') return 'Chưa đúng. Đáp án: ' + (expected || '');
    return has(expected) ? 'Đáp án: ' + expected + ' · sẽ chấm khi có mạng' : 'Sẽ chấm khi có mạng';
  }

  function skipMessage(correct) {
    return correct ? 'Đúng rồi — đã tính mục này vào tiến độ.' : 'Chưa đúng — mục này vẫn ở hàng học.';
  }

  function shouldShowSwipeHint(display, coarse) { return !!coarse && !(display && display.swipeHintDone); }

  function swipeHintHtml() {
    return '<div class="jp-swipe-hint" role="note"><span>' + esc(SWIPE_HINT_TEXT) + '</span>'
      + '<button type="button" class="jp-btn" data-jp-swipe-hint-done>Đã hiểu</button></div>';
  }

  // ---- page -----------------------------------------------------------------------------------------------

  var RATE_GUARD_MS = 300;

  function isTyping(doc) {
    var a = doc && doc.activeElement;
    if (!a) return false;
    var tag = String(a.tagName || '').toUpperCase();
    return tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || !!a.isContentEditable;
  }

  function safeStorage() {
    try {
      var s = root.localStorage;
      if (s) { s.getItem('jpath.probe'); return s; }
    } catch (e) { /* private mode or blocked storage: the queue keeps events in memory */ }
    return null;
  }

  function coarsePointer() {
    try { return !!(root.matchMedia && root.matchMedia('(pointer: coarse)').matches); } catch (e) { return false; }
  }

  function mountPage(doc) {
    var d = doc || root.document;
    var el = d && d.getElementById('jpathStudyRoot');
    if (!el) return null;
    var sessionId = Number(el.getAttribute('data-session-id'));
    var api = root.JpathApi;
    var page = { el: el, doc: d, sessionId: sessionId, display: {}, flow: null, shownKey: null, shownAt: Date.now(),
      offline: root.navigator && root.navigator.onLine === false, blocked: false, notice: '', busy: false,
      checkFailed: null, fc: null, heldCheck: null, bookSeen: [], bookAt: null,
      paused: /[?&]paused=1(&|$)/.test(String((root.location && root.location.search) || '')) };
    var saver = D().createSaver({});
    page.saver = saver;
    page.controls = bindControls(el, { display: page.display, saver: saver, onChange: function (disp) {
      page.display = disp;
      draw(page);
    } });
    page.queue = root.JpathOfflineQueue.create({ sessionId: sessionId, storage: safeStorage(),
      send: function (batch) { return api.send('POST', BASE + '/sessions/' + sessionId + '/events', { events: batch }); },
      rejectedIds: rejectedIds,
      onChange: function (info) {
        if (info && info.dropped) dispatch(page, { type: 'DROPPED', n: info.dropped });
        else if (info && info.authRequired) setNotice(page, (info.error && info.error.message) || '');
        else if (info && info.pending === 0 && page.waiting) settled(page); // a timed retry sent the last ones
      } });
    page.queue.attach(root);
    page.deps = { uuid: function () { return root.JpathOfflineQueue.uuid(root.crypto); }, now: Date.now };

    el.addEventListener('click', function (ev) { onClick(page, ev); });
    page.onFlashcardShow = function () {
      if (page.rv && page.rv.away) { page.rv = null; reload(page).catch(function () {}); return; } // Back from the review flashcard
      var returnedSet = null;
      try { returnedSet = root.sessionStorage && root.sessionStorage.getItem('jlas.path.fcBackSet'); } catch (e) { returnedSet = null; }
      if (page.fc && page.fc.url && returnedSet === String(new URL(page.fc.url, root.location.href).searchParams.get('setId'))) {
        try { root.sessionStorage.removeItem('jlas.path.fcBackSet'); } catch (e) { /* session storage unavailable */ }
        page.fc.tab = null;
        page.fc.recallComplete = false;
        reload(page).catch(function () {});
      }
    };
    root.addEventListener('pageshow', page.onFlashcardShow);
    el.addEventListener('submit', function (ev) { onSubmit(page, ev); });
    el.addEventListener('pointerdown', function (ev) { onPointerDown(page, ev); });
    el.addEventListener('pointerup', function (ev) { onPointerUp(page, ev); });
    d.addEventListener('keydown', function (ev) { onKey(page, ev); });
    if (typeof root.addEventListener === 'function') {
      root.addEventListener('offline', function () { page.offline = true; draw(page); });
      root.addEventListener('online', function () {
        page.offline = false;
        draw(page);
        page.queue.flush().then(function (r) { afterFlush(page, r); }, function () {});
      });
      root.addEventListener('pagehide', function () { page.queue.flush().catch(function () {}); });
    }

    var settings = api.get(BASE + '/settings').then(function (s) { return (s && s.display) || {}; },
      function () { return {}; });
    var flushed = page.queue.pending().length > 0
      ? page.queue.flush().catch(function () { return null; }) : Promise.resolve(null);
    Promise.all([settings, flushed.then(function () { return api.get(BASE + '/sessions/' + sessionId); })])
      .then(function (res) {
        page.display = res[0];
        page.controls.set(page.display);
        start(page, res[1]);
      }, function (err) { fail(page, err); });
    return page;
  }

  function fail(page, err) {
    page.el.setAttribute('aria-busy', 'false');
    // 15/12: the page's own back link already sits under the card; a second "Về lộ trình" doubled it
    var doc = root && root.document;
    var hasBack = !!(doc && doc.querySelector && doc.querySelector('.jp-ws__crumbs'));
    page.el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">' + esc((err && (err.code || err.status) && err.message) || 'Không tải được lượt học.')
      + '</p>' + (hasBack ? '' : '<a class="jp-btn" href="/learning">Về lộ trình</a>');
  }

  /** Owner 01/12: back from a practice check ("Quay lại buổi học", ?paused=1) must stay here, not open the check again. */
  function holdsCheck(paused, effect) {
    if (!paused || !effect) return false;
    return !!effect.issueCheck || (typeof effect.navigate === 'string' && effect.navigate.indexOf('/learning/jlpt/check/') === 0);
  }

  function runOrHold(page, effect) {
    if (!effect) return;
    if (holdsCheck(page.paused, effect)) { page.heldCheck = effect; draw(page); return; }
    runEffect(page, effect);
  }

  /* owner 15/12: "kiểm tra luôn" runs today's words as a study-ahead round: passing counts them, else the lesson waits */
  var DIRECT_KEY = 'jp-direct';
  function directRun(page) {
    try {
      var d = JSON.parse(root.sessionStorage.getItem(DIRECT_KEY) || 'null');
      return d && d.id === String(page.sessionId) ? d : null;
    } catch (e) { return null; }
  }

  function directCheck(page) {
    var run = newRun(page.flow);
    if (!run.length || page.opening) return;
    page.opening = true;
    var back = page.flow.session.tab;
    Promise.resolve(root.JpathApi.send('POST', BASE + '/sessions', { tab: run[0].itemType, mode: 'BROWSE', startItemCode: run[0].code, count: run.length })).then(function (res) {
      var id = res && (res.sessionId != null ? res.sessionId : res.id);
      if (id == null) throw new Error('');
      root.sessionStorage.setItem(DIRECT_KEY, JSON.stringify({ id: String(id), back: back, ran: false }));
      root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(id));
    }).catch(function (e) {
      page.opening = false;
      setNotice(page, (e && (e.code || e.status) && e.message) || 'Chưa mở được bài kiểm tra, hãy thử lại.');
    });
  }

  function backToLesson(page, d) {
    root.sessionStorage.removeItem(DIRECT_KEY);
    Promise.resolve(root.JpathApi.send('POST', BASE + '/sessions', { tab: d.back, mode: 'TODAY' })).then(function (res) {
      var id = res && (res.sessionId != null ? res.sessionId : res.id);
      root.location.replace(id == null ? DONE_URL : '/learning/jlpt/study?session=' + encodeURIComponent(id));
    }, function () { root.location.replace(DONE_URL); });
  }

  function start(page, session) {
    page.flow = initFlow(session);
    var direct = directRun(page);
    if (direct && !page.directSeen) {
      page.directSeen = true;
      if (direct.ran) { backToLesson(page, direct); return; }
      root.sessionStorage.setItem(DIRECT_KEY, JSON.stringify(Object.assign(direct, { ran: true })));
      draw(page);
      finishList(page);
      return;
    }
    draw(page);
    runOrHold(page, stepEffect(page.flow));
  }

  function reload(page) {
    page.loadFailed = false;
    return root.JpathApi.get(BASE + '/sessions/' + page.sessionId).then(function (s) { start(page, s); },
      function (err) {
        page.loadFailed = true;
        page.notice = (err && (err.code || err.status) && err.message) || NEED_NETWORK_TEXT;
        draw(page);
      });
  }

  /** Thử lại on the end screen: refused ratings first, then unsent ones, then the next cards. */
  function retryEnd(page) {
    page.offline = root.navigator && root.navigator.onLine === false;
    if (page.replayLeft) {
      var left = page.replayLeft;
      page.replayLeft = null;
      page.loadFailed = false;
      replay(page, left);
    } else if (page.waiting) {
      whenSaved(page, page.waiting);
    } else {
      resync(page);
    }
  }

  function setNotice(page, text) {
    page.notice = text || '';
    var st = page.el.querySelector('[data-jp-status]');
    if (st) st.textContent = page.notice;
  }

  function dispatch(page, action) {
    if (!page.flow) return;
    var r = reduce(page.flow, action, page.deps);
    if (r.event) {
      if (!page.queue.enqueue(r.event)) {
        page.blocked = true;
        page.notice = NEED_NETWORK_TEXT;
        draw(page);
        return;
      }
    }
    var changed = r.flow !== page.flow;
    if (changed && action && action.type === 'FLIP') page.justFlipped = true;
    page.flow = r.flow;
    if (changed) draw(page);
    if (r.event) page.queue.flush().then(function (res) { afterFlush(page, res); }, function () {});
    if (r.effect) runEffect(page, r.effect);
  }

  function rejectedIds(result) {
    return list(result && result.outcomes).filter(function (o) { return o && o.status === 'REJECTED'; })
      .map(function (o) { return o.clientEventId; });
  }

  function afterFlush(page, res) {
    if (!res || !page.flow) return;
    var retype = page.flow.retype;
    var batch = res.result;
    if (!batch) {
      if (retype && !retype.verdict && res.kept > 0) dispatch(page, { type: 'RETYPE_RESULT', outcome: null });
      return;
    }
    var outcomes = list(batch.outcomes);
    if (retype && !retype.verdict) {
      var mine = outcomes.filter(function (o) { return o && o.clientEventId === retype.eventId; })[0];
      if (mine) dispatch(page, { type: 'RETYPE_RESULT', outcome: mine });
    }
    if (outcomes.some(function (o) { return o && o.status === 'REJECTED'; })) {
      // owner 23/11: the server refused a rating made on a stale queue; those ratings and the ones still queued are
      // sent again on the reloaded session (same cards, same order) instead of being thrown away
      replay(page, list(res.rejected));
      return;
    }
    if (batch.session) dispatch(page, { type: 'SERVER_SYNC', session: batch.session, pending: page.queue.pending().length });
  }

  /** The study action that repeats {@code ev} on card {@code c}, or null when {@code c} is not that event's card. */
  function replayAction(ev, c) {
    if (!ev || !c || isCheck(c) || c.code !== ev.itemCode || c.itemType !== ev.itemType) return null;
    if (ev.action === 'FIRST_RATE' && c.kind === 'NEW') {
      return c.itemType === 'GRAMMAR' ? { type: 'NEXT', elapsedMs: ev.elapsedMs }
        : { type: 'RATE', rating: ev.rating, code: c.code, elapsedMs: ev.elapsedMs };
    }
    if (ev.action === 'REVIEW_RATE' && c.kind === 'REVIEW') {
      return { type: 'RATE', rating: ev.rating, code: c.code, elapsedMs: ev.elapsedMs };
    }
    return null;
  }

  /**
   * Replays {@code events} (ratings the server has not applied) on {@code flow}, a session fresh from the server:
   * {events: new events with the right positions, flow, rest: the ones that no longer fit (other card, end of the
   * loaded cards)}.
   */
  function rebase(flow, events, deps) {
    var f = flow;
    var out = [];
    var rest = list(events).slice();
    while (rest.length) {
      var act = replayAction(rest[0], f.cards[0]);
      if (!act) break;
      var r = reduce(f, act, deps);
      if (!r.event) break;
      out.push(r.event);
      f = r.flow;
      rest.shift();
    }
    return { flow: f, events: out, rest: rest };
  }

  var REPLAY_LOST_TEXT = ' thẻ không gửi được vì lượt học đã đổi, các thẻ đó sẽ được hỏi lại.';

  function replay(page, rejected) {
    page.replaying = true;
    return root.JpathApi.get(BASE + '/sessions/' + page.sessionId).then(function (s) {
      var events = list(rejected).concat(page.queue.pending());
      page.queue.clear();
      var fresh = initFlow(s);
      fresh.lastType = page.flow ? page.flow.lastType : null;
      var r = rebase(fresh, events, page.deps);
      r.events.forEach(function (e) { page.queue.enqueue(e); });
      page.flow = r.flow;
      var more = r.rest.length > 0 && r.events.length > 0 && !r.flow.cards[0];
      page.replaying = more;
      if (r.rest.length && !more) page.notice = r.rest.length + REPLAY_LOST_TEXT;
      draw(page);
      var flushed = page.queue.flush();
      if (more) {
        return flushed.then(function () { return replay(page, r.rest); });
      }
      flushed.then(function (res) { afterFlush(page, res); settled(page); }, function () {});
      runOrHold(page, stepEffect(page.flow));
      return null;
    }, function () {
      page.replaying = false;
      // the refused ratings stay on the page (the rest stay queued): Thử lại sends them on a fresh session
      page.replayLeft = list(rejected);
      page.loadFailed = true;
      draw(page);
    });
  }

  /** Runs {@code then} once every rating is on the server; the page shows "Đang lưu" (Thử lại when sending fails). */
  function whenSaved(page, then) {
    page.waiting = then;
    page.saveFailed = false;
    draw(page);
    page.queue.flush().then(function (res) { afterFlush(page, res); settled(page); }, function () { settled(page); });
  }

  function settled(page) {
    if (!page.waiting || page.replaying) return;
    if (page.queue.pending().length) {
      page.saveFailed = true;
      draw(page);
      return;
    }
    var then = page.waiting;
    page.waiting = null;
    page.saveFailed = false;
    then();
  }

  /* owner 15/12: studying a whole part ahead or again goes Từ vựng → Kanji → Ngữ pháp, one session each */
  function aheadChain(flow) {
    try {
      var c = JSON.parse(root.sessionStorage.getItem('jp-ahead') || 'null');
      return c && flow && flow.session && flow.session.mode === 'BROWSE' && c.sessionId === String(flow.sessionId) && c.steps[c.at] ? c : null;
    } catch (e) { return null; }
  }
  function barHtml(banner, page, live) {
    var f = page.flow, c = aheadChain(f);
    if (!c) return stepsHtml(live.steps, live.minutesLeft, f.session.tab);
    var steps = c.steps.map(function (st, k) {
      if (k === c.at) {
        var mine = list(live.steps).filter(function (x) { return x && x.key === st.tab; })[0];
        if (mine) return Object.assign({}, mine, { active: true });
      }
      return { key: st.tab, done: k < c.at ? st.n : 0, total: st.n, complete: k < c.at, active: k === c.at };
    });
    return stepsHtml(steps, live.minutesLeft, 'COMBINED');
  }
  function nextAhead(page, url) {
    var c = aheadChain(page.flow);
    if (!c || !root.JpathApi) return false;
    var at = c.at + 1;
    if (at >= c.steps.length) { root.sessionStorage.removeItem('jp-ahead'); return false; }
    var step = c.steps[at];
    Promise.resolve(root.JpathApi.send('POST', BASE + '/sessions', { tab: step.tab, mode: 'BROWSE', startItemCode: step.code, count: step.n ? Math.min(200, step.n) : undefined })).then(function (res) {
      var id = res && (res.sessionId != null ? res.sessionId : res.id);
      if (id == null) throw new Error('');
      root.sessionStorage.setItem('jp-ahead', JSON.stringify({ at: at, sessionId: String(id), steps: c.steps }));
      root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(id));
    }).catch(function (e) {
      root.sessionStorage.removeItem('jp-ahead');
      page.el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">' + esc((e && (e.code || e.status) && e.message) || 'Chưa mở được kỹ năng tiếp theo.')
        + '</p><a class="jp-btn" href="' + esc(url) + '">Về lộ trình</a>';
    });
    return true;
  }

  function leave(page, url) {
    page.leaving = url;
    whenSaved(page, function () {
      draw(page);
      if (url === doneUrl(page.flow) && nextAhead(page, url)) return;
      // owner 04/12: a check opened from the round replaces it, so Back never reopens the round into the check again
      if (/^\/learning\/jlpt\/check\//.test(String(url))) { root.location.replace(url); return; }
      // owner 10/12: the whole day done (and no multi-path run going on) -> the "Xong hôm nay" page (mockup trang-11)
      var http = root.JpathApi, run = root.LearningRun;
      if (url === DONE_URL && http && !(run && run.active && run.active())) {
        Promise.resolve(http.get(BASE + '/today/summary')).then(function (sm) {
          root.location.assign(sm && sm.allDone ? '/learning/jlpt/done' : url);
        }, function () { root.location.assign(url); });
        return;
      }
      root.location.assign(url);
    });
  }

  /** The loaded cards ran out: wait for the ratings to reach the server, then load the next cards. */
  function resync(page) {
    whenSaved(page, function () { reload(page); });
  }

  function runEffect(page, effect) {
    if (effect.navigate) leave(page, effect.navigate);
    else if (effect.reload) resync(page);
    else if (effect.issueCheck) issueCheck(page, effect.issueCheck);
    else if (effect.play) D().playAudio(effect.play);
  }

  function issueCheck(page, req) {
    if (page.busy) return;
    page.checkFailed = null;
    if (page.offline) { page.checkFailed = req; draw(page); return; }
    page.busy = true;
    page.queue.flush().then(function () {
      if (page.queue.pending().length) throw new Error(CHECK_NEEDS_NETWORK_TEXT);
      return root.JpathApi.send('POST', BASE + '/checks', req);
    }).then(function (check) {
      page.busy = false;
      if (!check || !check.token) throw new Error(CHECK_NEEDS_NETWORK_TEXT);
      root.location.replace('/learning/jlpt/check/' + encodeURIComponent(check.token) + '?session=' + page.sessionId);
    }).catch(function () {
      page.busy = false;
      page.checkFailed = req;
      draw(page);
    });
  }

  function skip(page) {
    var c = page.flow && page.flow.cards[0];
    if (!c || c.repeat || page.busy) return;
    if (page.offline) { setNotice(page, NEED_NETWORK_TEXT); return; }
    page.busy = true;
    var api = root.JpathApi;
    // SKIP_KNOWN on the current step: the server issues the session-bound SKIP_ONE check, so a right answer counts
    // the item and moves the session on (the list drawer's /known route is a free check that moves nothing).
    var ev = makeEvent(page.flow, c, 'SKIP_KNOWN', null, null, Date.now() - (page.shownAt || Date.now()), page.deps);
    page.queue.flush().then(function () {
      if (page.queue.pending().length) throw new Error(NEED_NETWORK_TEXT);
      return api.send('POST', BASE + '/sessions/' + page.sessionId + '/events', { events: [ev] });
    }).then(function (batch) {
      var res = list(batch && batch.outcomes).filter(function (o) { return o && o.clientEventId === ev.clientEventId; })[0];
      if (!res || res.status === 'REJECTED' || !res.checkToken) {
        page.busy = false;
        return reload(page).then(function () { return null; });
      }
      var slot = page.el.querySelector('[data-jp-inline-check]');
      if (!slot || !root.JpathCheck || typeof root.JpathCheck.mountInline !== 'function') {
        root.location.replace('/learning/jlpt/check/' + encodeURIComponent(res.checkToken) + '?session=' + page.sessionId);
        return null;
      }
      slot.hidden = false;
      return root.JpathCheck.mountInline(slot, res.checkToken, { embedded: true }).then(function (result) {
        return skipMessage(!!(result && result.passed));
      });
    }).then(function (message) {
      page.busy = false;
      if (message === null) return;
      return reload(page).then(function () { setNotice(page, message); });
    }).catch(function (err) {
      page.busy = false;
      setNotice(page, (err && (err.code || err.status) && err.message) || NEED_NETWORK_TEXT);
    });
  }

  function unavailable(c) {
    return !!c && !isCheck(c) && !has(c.expression) && !(c.kana && has(c.kana.kana))
      && !(c.grammar && has(c.grammar.pattern));
  }

  // ---- owner 18/11: new words/kanji as a list + the team's flashcard ---------------------------------------
  /** The new VOCAB/KANJI cards in a row from the current one (no repeats); [] when the card is not one. */
  function newRun(flow) {
    var cards = (flow && flow.cards) || [];
    var c = cards[0];
    if (!c || c.kind !== 'NEW' || c.repeat || (c.itemType !== 'VOCAB' && c.itemType !== 'KANJI')) return [];
    var out = [];
    for (var i = 0; i < cards.length; i++) {
      var k = cards[i];
      if (k.kind !== 'NEW' || k.repeat || k.itemType !== c.itemType) break;
      out.push(k);
    }
    return out;
  }

  function listRowHtml(c) {
    var k = c.kanji || {};
    var head = c.itemType === 'KANJI'
      ? '<span class="jp-wlist__word" lang="ja">' + esc(c.expression || k.character || '') + '</span>'
        + (has(k.hanViet || c.hanViet) ? '<span class="jp-wlist__hv">' + esc(String(k.hanViet || c.hanViet).toUpperCase()) + '</span>' : '')
      : '<span class="jp-wlist__word" lang="ja">' + esc(c.expression || '') + '</span>'
        + (has(c.reading) && c.reading !== c.expression ? '<span class="jp-wlist__reading" lang="ja">' + esc(c.reading) + '</span>' : '');
    var meaning = c.meaning || c.meaningVi || k.meaningsVi || '';
    // owner 18/12: a Kanji row opens "Luyện viết" for that character, and can be picked for a writing round
    var w = c.itemType === 'KANJI' && c.code ? ' data-write-item="' + esc(JSON.stringify({ itemType: 'KANJI', code: c.code })) + '"' : '';
    return '<li class="jp-wlist__row' + (w ? ' jp-wlist__row--write' : '') + '"' + w + '><div class="jp-wlist__head">' + head + '</div>'
      + '<span class="jp-wlist__meaning">' + esc(meaning) + '</span>'
      + (c.audioUrl ? '<button type="button" class="jp-icon-btn" data-jp-list-audio="' + esc(c.audioUrl) + '" aria-label="Nghe">'
        + '<i class="fa-solid fa-volume-high" aria-hidden="true"></i></button>' : '')
      + '</li>';
  }

  function listHtml(run, fc) {
    var kanji = run[0].itemType === 'KANJI';
    var what = kanji ? 'chữ Kanji' : run[0].itemType === 'GRAMMAR' ? 'mẫu ngữ pháp' : 'từ mới';
    var isBrowse = !!(fc && fc.isBrowse);
    var canCheck = !!(fc && (fc.recallComplete || isBrowse));
    var recallDone = !!(fc && fc.recallComplete);
    var progress = isBrowse
      ? '<span class="jp-wlist__progress">Đạt bài kiểm tra thì được tính tiến độ</span>'
      : '<span class="jp-wlist__progress">' + (recallDone ? 'Đã xong Flashcard Ghi nhớ'
        : (fc && fc.remembered > 0 ? 'Đang nhớ ' + fc.remembered + '/' + fc.total + ' thẻ · ' : '') + 'Đã thuộc thì kiểm tra luôn, chưa đạt thì học') + '</span>';
    return '<section class="jp-card jp-wlist" data-write-scope aria-label="Danh sách ' + what + '">'
      + '<div class="jp-wlist__top"><h2 class="jp-wlist__title">' + (!isBrowse && fc && fc.dayTarget > run.length
        ? 'Lượt này ' + run.length + ' ' + what + ' · cả ngày ' + fc.dayTarget
        : run.length + ' ' + what + (isBrowse ? ' của phần này' : ' hôm nay')) + '</h2>' + progress + '</div>'
      + (kanji && root.JpathWriting && root.JpathWriting.barHtml ? root.JpathWriting.barHtml('KANJI', run.map(function (c) { return c.code; }), { noTrigger: true }) : '')
      + '<ul class="jp-wlist__list">' + run.map(listRowHtml).join('') + '</ul>'
      + '<div class="jp-wlist__actions">'
      + (kanji && root.JpathWriting && root.JpathWriting.triggerHtml ? root.JpathWriting.triggerHtml() : '')
      + '<button type="button" class="' + (canCheck && !isBrowse ? 'jp-link-btn' : (!canCheck ? 'jp-btn jp-btn--primary' : 'jp-btn')) + '" data-jp-list-fc' + (fc && fc.loading ? ' aria-busy="true" disabled' : '') + '>'
      + (fc && fc.loading ? 'Đang mở' : isBrowse ? 'Học bằng flashcard' : recallDone ? 'Ôn lại flashcard' : 'Học flashcard Ghi nhớ') + '</button>'
      + '<button type="button" class="jp-btn' + (canCheck ? ' jp-btn--primary' : '') + '" data-jp-list-done>' + (canCheck ? 'Làm bài kiểm tra' : 'Kiểm tra luôn') + '</button>'
      + '</div></section>';
  }

  /** Today's (or matching part's) flashcard set of this tab and its "Đã nhớ x/y". */
  function loadListSet(page, tab, firstCode) {
    var isBrowse = !!(page.flow && page.flow.session && page.flow.session.mode === 'BROWSE');
    if (page.fc && page.fc.tab === tab && page.fc.firstCode === firstCode && page.fc.isBrowse === isBrowse) return;
    var fc = { tab: tab, firstCode: firstCode, isBrowse: isBrowse, remembered: 0, total: 0, url: null, ready: false };
    page.fc = fc;
    // QA 17/12: today's 20 words come in groups of 10; the title names the day's total so "10 từ" is not read as all
    if (!isBrowse) Promise.resolve(root.JpathApi.send('GET', BASE + '/today')).then(function (t) {
      var x = ((t && t.tabs) || []).filter(function (r) { return r && r.tab === tab; })[0];
      if (x && page.fc === fc && x.newTarget > 0) { fc.dayTarget = x.newTarget; draw(page); }
    }).catch(function () { /* the title keeps the group's own count */ });
    fc.promise = Promise.resolve(root.JpathApi.send('GET', BASE + '/flashcards?tab=' + encodeURIComponent(tab))).then(function (res) {
      fc.ready = true;
      var parts = (res && res.parts) || [];
      var matched = (firstCode && parts.filter(function (x) {
        return x && (x.firstItemCode === firstCode
          || (Array.isArray(x.itemCodes) && x.itemCodes.indexOf(firstCode) >= 0)
          || (Array.isArray(x.items) && x.items.some(function (it) { return it && it.code === firstCode; })));
      })[0]) || parts.filter(function (x) { return x && /^TODAY/.test(x.status); })[0];
      if (!matched || page.fc !== fc) return;
      fc.part = matched.index;
      if (!matched.setId) { if (isBrowse) draw(page); return; } // made on the first click (openListSet)
      fc.remembered = matched.remembered; fc.total = matched.total; fc.url = matched.url;
      fc.recallComplete = !!matched.recallComplete;
      // owner 04/12: back from a finished Recall round the save can land a moment after this page asks; ask again
      // a few times for that set, so "Làm bài kiểm tra" opens without a reload
      var back = null;
      try { back = root.sessionStorage && root.sessionStorage.getItem('jlas.path.fcBackSet'); } catch (e) { back = null; }
      if (back && String(matched.setId) === back) {
        if (fc.recallComplete || (fc.backTries || 0) >= 4) {
          try { root.sessionStorage.removeItem('jlas.path.fcBackSet'); } catch (e) { /* session storage unavailable */ }
        } else {
          var tries = (fc.backTries || 0) + 1;
          root.setTimeout(function () {
            if (page.fc !== fc) return;
            page.fc = null;
            loadListSet(page, tab, firstCode);
            if (page.fc) page.fc.backTries = tries;
          }, 1200);
        }
      }
      draw(page);
    }, function () { fc.ready = true; /* the list still works without flashcards */ });
  }

  function openListSet(page) {
    var fc = page.fc;
    var back = root.location.pathname + root.location.search;
    var go = function (url) {
      var setId = new URL(url, root.location.href).searchParams.get('setId');
      try { if (setId && root.sessionStorage) root.sessionStorage.setItem('jlas.path.fcBackSet', setId); } catch (e) { /* session storage unavailable */ }
      root.location.assign(url + '&back=' + encodeURIComponent(back));
    };
    if (fc && fc.promise && !fc.ready && !fc.waitingReady) {
      fc.waitingReady = true; fc.loading = true; draw(page);
      fc.promise.then(function () { fc.waitingReady = false; fc.loading = false; openListSet(page); });
      return;
    }
    if (fc && fc.url) { go(fc.url); return; }
    if (fc && fc.part != null && !fc.loading) {
      // today's set is not made yet: make it now, as the part map's button does
      fc.loading = true; draw(page);
      Promise.resolve(root.JpathApi.send('POST', BASE + '/flashcards/open?tab=' + encodeURIComponent(fc.tab)
        + '&part=' + encodeURIComponent(fc.part))).then(function (set) {
        fc.loading = false;
        if (set && set.url) { fc.url = set.url; fc.recallComplete = false; fc.openedAt = new Date().toISOString(); go(set.url); return; }
        draw(page); setNotice(page, 'Chưa mở được bộ thẻ, thử lại sau ít phút');
      }, function () { fc.loading = false; draw(page); setNotice(page, 'Chưa mở được bộ thẻ, thử lại sau ít phút'); });
      return;
    }
    setNotice(page, 'Chưa mở được bộ thẻ, thử lại sau ít phút');
  }

  /** The required flashcard session must be completed before the path quick check can start. */
  function finishList(page) {
    if (page.blocked || page.replaying || page.waiting) return;
    if (!page.fc) return;
    if (!page.fc.recallComplete && !page.fc.isBrowse) { directCheck(page); return; }
    var run = newRun(page.flow);
    run.forEach(function (c) {
      var cur = current(page);
      if (!cur || cur.code !== c.code) return;
      dispatch(page, { type: 'RATE', rating: 'REMEMBERED', code: c.code, elapsedMs: elapsed(page) });
    });
  }

  // ---- owner 03/12: due cards are reviewed with the same list + flashcard as new words ----------------------
  function isReviewRun(flow) {
    var c = flow && flow.cards && flow.cards[0];
    return !!c && !flow.retype && !c.repeat && (c.kind === 'REVIEW' || c.kind === 'RETYPE');
  }

  function reviewListHtml(rv) {
    if (!rv || !rv.set) {
      return '<section class="jp-card jp-wlist" aria-busy="true"><p class="jp-study-muted" role="status">'
        + (rv && rv.finishing ? 'Đang lưu kết quả ôn' : 'Đang tải thẻ cần ôn') + '</p></section>';
    }
    return '<section class="jp-card jp-wlist" aria-label="Thẻ cần ôn">'
      + '<div class="jp-wlist__top"><h2 class="jp-wlist__title">' + rv.set.total + ' thẻ cần ôn</h2>'
      + '<span class="jp-wlist__progress">Ôn xong sẽ sang phần tiếp theo</span></div>'
      + '<p class="jp-study-muted">Gồm mục đã học đến lúc ôn và mục bạn làm sai. Thẻ chưa tới lượt hôm nay sẽ dời sang ngày sau.</p>'
      + '<div class="jp-wlist__actions"><button type="button" class="jp-btn jp-btn--primary" data-jp-review-fc'
      + (rv.opening ? ' aria-busy="true" disabled' : '') + '>' + (rv.opening ? 'Đang mở' : 'Ôn bằng flashcard') + '</button></div>'
      // folded: the meanings are the answers of the review
      + '<details><summary class="jp-link-btn">Xem danh sách</summary><ul class="jp-wlist__list">'
      + list(rv.set.items).map(listRowHtml).join('') + '</ul></details></section>';
  }

  function reviewUrl(page, action) {
    return BASE + '/flashcards/review' + (action || '') + '?session=' + encodeURIComponent(page.sessionId);
  }

  /** The review cards of this step; a finished Recall is saved at once and the session goes on. */
  function loadReview(page) {
    var key = page.sessionId + '|' + page.flow.position;
    if (page.rv && (page.rv.key === key || page.rv.off)) return; // off: one by one until the page opens again
    var rv = { key: key };
    page.rv = rv;
    Promise.resolve(page.queue.flush()).then(function () {
      return root.JpathApi.send('GET', reviewUrl(page));
    }).then(function (set) {
      if (page.rv !== rv) return null;
      if (!set || !set.total) { rv.off = true; draw(page); return null; }
      if (!set.complete) { rv.set = set; draw(page); return null; }
      rv.finishing = true; draw(page);
      return Promise.resolve(root.JpathApi.send('POST', reviewUrl(page, '/finish'))).then(function (res) {
        return reload(page).then(function () {
          if (page.rv === rv && key === page.sessionId + '|' + page.flow.position) { rv.off = true; draw(page); return; } // nothing was saved
          if (res && res.reviewed) {
            setNotice(page, 'Đã ôn ' + res.reviewed + ' thẻ' + (res.forgotten ? ', ' + res.forgotten + ' thẻ chưa nhớ sẽ quay lại sớm' : ''));
          }
        });
      });
    }).catch(function () {
      // no network or no set: the cards are still reviewed one by one on this page
      if (page.rv === rv) { rv.off = true; draw(page); }
    });
  }

  function openReview(page) {
    var rv = page.rv;
    if (!rv || rv.opening) return;
    rv.opening = true; draw(page);
    var failed = function () { rv.opening = false; draw(page); setNotice(page, 'Chưa mở được bộ thẻ, thử lại sau ít phút'); };
    Promise.resolve(root.JpathApi.send('POST', reviewUrl(page, '/open'))).then(function (set) {
      if (!set || !set.url) { failed(); return; }
      rv.away = true;
      root.location.assign(set.url + '&back=' + encodeURIComponent(root.location.pathname + root.location.search));
    }, failed);
  }

  // ---- end of the loaded cards (owner 23/11: never a blank "Đã học xong" while ratings are still being sent) -----

  function endState(page) {
    var f = page.flow || {};
    var pending = page.queue ? page.queue.pending().length : 0;
    return { pending: pending, saving: !!page.waiting || !!page.replaying || pending > 0,
      failed: !!page.saveFailed, loadFailed: !!page.loadFailed || !!page.replayLeft,
      finished: f.status === 'COMPLETED' || (Number(f.position) || 0) >= (Number(f.total) || 0),
      backUrl: page.leaving && /^\/learning(?:[/?]|$)/.test(page.leaving) ? page.leaving : doneUrl(f),
      next: nextStepLabel(f), notice: page.notice || '' };
  }

  /** The first part of the session not finished yet ("Chữ cái"), or null. */
  function nextStepLabel(flow) {
    var s = (flow && flow.session) || {};
    var st = list(s.steps).filter(function (x) { return x && STEP_LABEL[x.key] && !x.complete; })[0];
    if (!st) return null;
    return st.key === 'VOCAB' && s.tab && s.tab !== 'COMBINED' ? SPLIT_VOCAB_LABEL : STEP_LABEL[st.key];
  }

  /** owner 18/12: back from the check, rebuild the studied list from today's history (other tab / device). */
  function loadBackRun(page) {
    page.backRunAsked = true;
    var s = (page.flow && page.flow.session) || {};
    var tab = s.tab && s.tab !== 'COMBINED' ? s.tab : null;
    var steps = list(s.steps).filter(function (x) { return x && (x.key === 'VOCAB' || x.key === 'KANJI' || x.key === 'GRAMMAR'); });
    var type = tab || (steps[0] && steps[0].key);
    // kana rows, skills and the like have no word list to go back to: their day page is the start
    if (!/^(VOCAB|KANJI|GRAMMAR)$/.test(type || '')) { root.location.assign('/learning/jlpt/day'); return; }
    var n = steps.reduce(function (a, x) { return a + (Number(x.total) || 0); }, 0) || 10;
    var d = new Date(), iso = d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2);
    var row = function (it) {
      return { itemType: type, code: it.code, kind: 'NEW', expression: it.label || it.expression || '',
        reading: type === 'KANJI' ? '' : (it.reading || ''), hanViet: type === 'KANJI' ? (it.hanViet || it.reading || '') : '',
        meaning: it.meaning || it.meaningVi || '' };
    };
    Promise.resolve(root.JpathApi.send('GET', BASE + '/history/' + iso)).catch(function () { return null; }).then(function (h) {
      var items = list(h && h.items).filter(function (it) { return it && it.itemType === type && it.code; });
      var cur = page.flow && page.flow.cards && page.flow.cards[0];
      var last = cur && cur.itemType === type && cur.kind === 'NEW' ? cur.code : (items.length ? items[items.length - 1].code : null);
      if (!last) return null;
      // the whole part the learner was on, as the list showed it first (not only today's touched items)
      return Promise.resolve(root.JpathApi.send('GET', BASE + '/parts?tab=' + encodeURIComponent(type))).then(function (p) {
        var part = list((p && p.parts) || p).filter(function (x) {
          return x && list(x.items).some(function (it) { return it && it.code === last; });
        })[0];
        return part ? list(part.items).map(row) : items.slice(-n).map(row);
      });
    }).then(function (run) {
      page.backRun = run || [];
      if (!page.backRun.length) { root.location.assign('/learning/jlpt/day'); return; }
      try { root.localStorage.setItem('jpListRun:' + (s.sessionId || ''), JSON.stringify(page.backRun)); } catch (e) { /* ignore */ }
      draw(page);
    }, function () { root.location.assign('/learning/jlpt/day'); });
  }

  /** owner 18/12: "Học lại" at the end opens a fresh round of the same cards from the first one. */
  function relearnEnd(page, b) {
    var s = (page.flow && page.flow.session) || {};
    var run = [];
    try { run = JSON.parse(root.sessionStorage.getItem('jpListRun:' + (s.sessionId || s.id || '')) || '[]') || []; } catch (e) { run = []; }
    if (!run.length || !root.JpathApi) { root.location.assign('/learning/jlpt/day'); return; }
    b.disabled = true;
    Promise.resolve(root.JpathApi.send('POST', BASE + '/sessions', { tab: run[0].itemType, mode: 'BROWSE', startItemCode: run[0].code, count: run.length }))
      .then(function (v) {
        if (v && v.sessionId != null) root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(v.sessionId));
        else root.location.assign('/learning/jlpt/day');
      }, function () { b.disabled = false; root.location.assign('/learning/jlpt/day'); });
  }

  function endHtml(st) {
    var back = function (primary) {
      return '<a class="' + (primary ? 'jp-btn jp-btn--primary' : 'jp-link-btn') + '" href="' + esc(st.backUrl) + '">Về Lộ trình học</a>';
    };
    var retry = '<button type="button" class="jp-btn jp-btn--primary" data-jp-retry-end>Thử lại</button>';
    // owner 23/11: the end of the loaded cards always says what comes next and offers it, never a dead end
    var goOn = st.next ? '<button type="button" class="jp-btn jp-btn--primary" data-jp-retry-end>Học tiếp ' + esc(st.next) + '</button>' : '';
    var title;
    var text;
    var actions = '';
    if (st.saving && st.failed) {
      title = 'Chưa gửi được ' + st.pending + ' kết quả';
      text = 'Kết quả vẫn được giữ trên máy này. Kiểm tra mạng rồi bấm Thử lại.';
      actions = retry + back(false);
    } else if (st.loadFailed) {
      title = 'Chưa tải được thẻ tiếp theo';
      text = st.notice || NEED_NETWORK_TEXT;
      actions = (goOn || retry) + back(false);
    } else if (st.saving) {
      title = 'Đang lưu kết quả';
      text = st.pending > 0 ? 'Đang gửi ' + st.pending + ' thẻ vừa chấm lên máy chủ, chờ một chút.' : 'Đang hoàn tất lượt học, chờ một chút.';
    } else if (st.finished && !st.next) {
      title = 'Đã học xong lượt này';
      text = 'Kết quả đã được lưu.';
      // owner 18/12: learn the same cards again from the first one, or read the day's summary; "Về lộ trình" sits below the card
      actions = '<button type="button" class="jp-btn" data-jp-relearn>Học lại</button>'
        + (/tab=kana/.test(st.backUrl || '') ? back(true)
          : '<a class="jp-btn jp-btn--primary" href="/learning/jlpt/done">Xem tóm tắt</a>');
    } else {
      title = st.next ? 'Tiếp theo: ' + st.next : 'Đang tải thẻ tiếp theo';
      text = 'Đang mở phần tiếp theo, chờ một chút.';
      actions = goOn + back(false);
    }
    return '<section class="jp-card jp-study-end" role="status" aria-live="polite"' + (st.saving && !st.failed ? ' aria-busy="true"' : '') + '>'
      + '<h2 class="jp-study-end__title">' + esc(title) + '</h2><p class="jp-study-muted">' + esc(text) + '</p>'
      + (actions ? '<div class="jp-study-end__actions">' + actions + '</div>' : '') + '</section>';
  }

  function draw(page) {
    var el = page.el;
    var f = page.flow;
    if (!f) return;
    var s = f.session || {};
    var c = f.cards[0];
    el.setAttribute('aria-busy', 'false');
    var key = c ? f.position + '|' + c.kind + '|' + c.code : 'none';
    var fresh = key !== page.shownKey;
    if (fresh) { page.shownKey = key; page.shownAt = Date.now(); }
    // A redraw of the same card (server sync) keeps what the learner is typing.
    var oldInput = fresh ? null : el.querySelector('.jp-retype input');
    var typing = oldInput && !oldInput.disabled ? { value: oldInput.value, focused: page.doc.activeElement === oldInput }
      : null;
    var banner = page.offline ? '<p class="jp-study-offline" role="status">' + esc(OFFLINE_TEXT) + '</p>' : '';
    if (!c) {
      el.innerHTML = banner + endHtml(endState(page));
      return;
    }
    var body;
    if (isReviewRun(f)) loadReview(page);
    if (isReviewRun(f) && !page.rv.off) {
      var reviewSteps = viewSteps(f);
      el.innerHTML = banner + barHtml(banner, page, reviewSteps)
        + '<div class="jp-study-main">' + reviewListHtml(page.rv) + '</div>'
        + '<p class="jp-study-status" role="status" aria-live="polite" data-jp-status>' + esc(page.notice) + '</p>';
      D().rendered(el, page.doc);
      return;
    }
    var run = !f.retype ? newRun(f) : [];
    var listKey = 'jpListRun:' + (s.sessionId || s.id || '');
    if (run.length) {
      // owner 18/12: coming back mid-part shows the whole list of the part, as it was first shown, not only the cards left
      var saved = [];
      try { saved = JSON.parse(root.sessionStorage.getItem(listKey) || root.localStorage.getItem(listKey) || '[]') || []; } catch (e) { saved = []; }
      var inSaved = saved.some(function (x) { return x && x.code === run[0].code; });
      if (inSaved && saved.length >= run.length) run = saved;
      else if ((Number(f.position) || 0) > 0 && page.backRun && page.backRun.some(function (x) { return x.code === run[0].code; })) run = page.backRun;
      else if ((Number(f.position) || 0) > 0 && !page.backRunAsked) loadBackRun(page);
      else { try { root.sessionStorage.setItem(listKey, JSON.stringify(run)); root.localStorage.setItem(listKey, JSON.stringify(run)); } catch (e) { /* private mode */ } }
    } else if (c && isCheck(c) && page.heldCheck) {
      // owner 18/12: back from the check, the learner lands on the list they were studying, not a bare "Làm bài luyện"
      try { run = JSON.parse(root.sessionStorage.getItem(listKey) || root.localStorage.getItem(listKey) || '[]') || []; } catch (e) { run = []; }
      if (!run.length && page.backRun) run = page.backRun;
      if (!run.length && !page.backRunAsked) { loadBackRun(page); }
      page.listBack = run.length > 0;
      if (!run.length) {
        // never the bare "Bài luyện đang chờ bạn" card: the list is on its way
        el.innerHTML = banner + '<div class="jp-study-main"><section class="jp-card jp-wlist" aria-busy="true">'
          + '<div class="jp-skel" style="height:22px;width:40%;margin-bottom:14px"></div>'
          + '<div class="jp-skel" style="height:160px"></div></section></div>';
        return;
      }
    }
    if (run.length) {
      loadListSet(page, run[0].itemType, run[0].code);
      var listSteps = viewSteps(f);
      el.innerHTML = banner + barHtml(banner, page, listSteps)
        + '<div class="jp-study-main">' + (page.listBack && page.heldCheck
          ? listHtml(run, page.fc).replace(/data-jp-list-done>[^<]*</, 'data-jp-resume-check>Làm bài kiểm tra<')
          : listHtml(run, page.fc)) + '</div>'
        + '<p class="jp-study-status" role="status" aria-live="polite" data-jp-status>' + esc(page.notice) + '</p>';
      D().applyDisplay(el, page.display);
      D().rendered(el, page.doc);
      if (root.JpathWriting && root.JpathWriting.wireBars) root.JpathWriting.wireBars(el);
      if (fresh) page.notice = '';
      return;
    }
    if (isCheck(c) && page.heldCheck) {
      body = '<div class="jp-study-card jp-study-card--check"><p class="jp-study-muted">Bài luyện đang chờ bạn.</p>'
        + '<button type="button" class="jp-btn jp-btn--primary" data-jp-resume-check>Làm bài luyện</button></div>';
    } else if (isCheck(c) && page.checkFailed) {
      body = '<div class="jp-study-card jp-study-card--check"><p class="jp-alert" role="alert">'
        + esc(CHECK_NEEDS_NETWORK_TEXT) + '</p><button type="button" class="jp-btn jp-btn--primary" data-jp-retry-check>'
        + 'Thử lại</button></div>';
    } else if (unavailable(c)) {
      body = '<article class="jp-study-card"><p class="jp-study-muted">Mục này đang được cập nhật nội dung.</p></article>';
    } else if (isBook(page, c) && page.bookAt != null && page.bookSeen[page.bookAt]) {
      body = cardHtml(page.bookSeen[page.bookAt], page.display, false, {});
    } else {
      body = cardHtml(c, page.display, f.flipped, { retype: f.retype, flippedOnce: f.flippedOnce, flipCount: f.flipCount, justFlipped: !!page.justFlipped });
      page.justFlipped = false;
    }
    var hint = c.kind === 'NEW' && swipeRating(c, 'RIGHT') && shouldShowSwipeHint(page.display, coarsePointer())
      ? swipeHintHtml() : '';
    var live = viewSteps(f);
    el.innerHTML = banner + barHtml(banner, page, live)
      + '<div class="jp-study-main">' + body + '<div class="jp-study-inline-check"'
      + ' data-jp-inline-check hidden></div></div>' + hint
      + (isBook(page, c) ? bookNavHtml(page.bookSeen.length, grammarRun(f.cards), page.bookAt)
        : ratingButtonsHtml(c, f.flipped, { retype: f.retype, flippedOnce: f.flippedOnce, flipCount: f.flipCount }))
      + (page.waiting && page.saveFailed ? endHtml(endState(page)) : '')
      + '<p class="jp-study-status" role="status" aria-live="polite" data-jp-status>' + esc(page.notice) + '</p>';
    if (page.blocked) {
      Array.prototype.forEach.call(el.querySelectorAll('.jp-rate-bar button, .jp-retype button'), function (b) {
        b.disabled = true;
      });
    }
    D().applyDisplay(el, page.display);
    var cardEl = el.querySelector('.jp-study-card');
    if (cardEl) page.furigana = F().bindToggle(cardEl, !!page.display.furiganaHiddenAll);
    D().rendered(el, page.doc);
    var newInput = typing ? el.querySelector('.jp-retype input') : null;
    if (newInput) {
      newInput.value = typing.value;
      if (typing.focused && typeof newInput.focus === 'function') newInput.focus();
    }
    if (f.retype && f.retype.done) {
      var nextBtn = el.querySelector('[data-jp-next]');
      if (nextBtn && typeof nextBtn.focus === 'function') nextBtn.focus();
    } else if (fresh && c.kind === 'RETYPE') {
      var input = el.querySelector('.jp-retype input');
      if (input && typeof input.focus === 'function') input.focus();
    }
    if (fresh) {
      page.notice = '';
      var effect = newCardEffect(c, page.display);
      if (effect) runEffect(page, effect);
    }
  }

  function isBook(page, c) { return !!(c && c.itemType === 'GRAMMAR' && c.kind === 'NEW' && page.bookSeen); }

  function bookPrev(page) {
    if (!page.bookSeen.length) return;
    page.bookAt = page.bookAt == null ? page.bookSeen.length - 1 : Math.max(0, page.bookAt - 1);
    draw(page);
  }

  function bookNext(page) {
    if (page.bookAt != null) {
      page.bookAt = page.bookAt + 1 >= page.bookSeen.length ? null : page.bookAt + 1;
      draw(page);
      return;
    }
    var c = current(page);
    if (c && page.bookSeen.indexOf(c) < 0) page.bookSeen.push(c);
    next(page);
  }

  function elapsed(page) { return Math.max(0, Date.now() - page.shownAt); }

  function current(page) { return page.flow && page.flow.cards[0]; }

  function rate(page, rating) {
    var c = current(page);
    if (!c || page.blocked || page.replaying || page.waiting || elapsed(page) < RATE_GUARD_MS) return;
    dispatch(page, { type: 'RATE', rating: rating, code: c.code, elapsedMs: elapsed(page) });
  }

  function next(page) {
    if (page.blocked || page.replaying || page.waiting) return;
    dispatch(page, { type: 'NEXT', elapsedMs: elapsed(page) });
  }

  function playCurrent(page) {
    var c = current(page);
    if (c && c.audioUrl) D().playAudio(c.audioUrl);
  }

  // F196: the card's notebook flag flips after the server answers; the toast says what happened
  function toggleSaved(page) {
    var c = current(page);
    if (!c || !c.code || page.savingNote) return;
    var willSave = !c.notebook;
    page.savingNote = true;
    var url = BASE + '/items/' + encodeURIComponent(String(c.itemType).toLowerCase()) + '/' + encodeURIComponent(c.code) + '/notebook';
    var toast = function (m) { if (root.JlasToast && root.JlasToast.show) root.JlasToast.show(m); };
    Promise.resolve(root.JpathApi.send(willSave ? 'POST' : 'DELETE', url)).then(function () {
      c.notebook = willSave;
      toast(willSave ? 'Đã lưu vào Sổ tay Lộ trình học.' : 'Đã bỏ khỏi Sổ tay Lộ trình học.');
    }, function () { toast('Chưa lưu được. Thử lại sau.'); }).then(function () { page.savingNote = false; draw(page); });
  }

  function toggleFurigana(page) {
    var r = controlPatch(page.display, 'furigana');
    page.display = r.display;
    page.controls.set(page.display);
    page.saver.save(r.patch);
    draw(page);
  }

  // Focus stays where it was: moving it onto a rating button would let a second Space rate the card.
  function flip(page) { dispatch(page, { type: 'FLIP' }); }

  function onClick(page, ev) {
    var t = ev.target;
    if (!t || typeof t.closest !== 'function') return;
    if (t.closest('[data-jp-audio]')) { playCurrent(page); return; }
    var la = t.closest('[data-jp-list-audio]');
    if (la) { D().playAudio(la.getAttribute('data-jp-list-audio')); return; }
    if (t.closest('[data-jp-list-fc]')) { openListSet(page); return; }
    if (t.closest('[data-jp-review-fc]')) { openReview(page); return; }
    if (t.closest('[data-jp-list-done]')) { finishList(page); return; }
    if (t.closest('[data-jp-save]')) { ev.stopPropagation(); toggleSaved(page); return; }
    if (t.closest('[data-jp-flip]')) { flip(page); return; }
    var btn = t.closest('[data-jp-rate]');
    if (btn) { rate(page, btn.getAttribute('data-jp-rate')); return; }
    if (t.closest('[data-jp-next]')) { next(page); return; }
    if (t.closest('[data-jp-skip]')) { skip(page); return; }
    if (t.closest('[data-jp-retry-end]')) { retryEnd(page); return; }
    if (t.closest('[data-jp-relearn]')) { relearnEnd(page, t.closest('[data-jp-relearn]')); return; }
    if (t.closest('[data-jp-book-prev]')) { bookPrev(page); return; }
    if (t.closest('[data-jp-book-next]')) { bookNext(page); return; }
    if (t.closest('[data-jp-resume-check]')) {
      var held = page.heldCheck;
      page.heldCheck = null;
      page.paused = false;
      if (held) runEffect(page, held);
      return;
    }
    if (t.closest('[data-jp-retry-check]')) {
      var req = page.checkFailed;
      page.offline = root.navigator && root.navigator.onLine === false;
      if (req) issueCheck(page, req);
      return;
    }
    if (t.closest('[data-jp-swipe-hint-done]')) {
      page.display = Object.assign({}, page.display, { swipeHintDone: true });
      page.controls.set(page.display);
      page.saver.save({ swipeHintDone: true });
      draw(page);
      return;
    }
    var cardEl = t.closest('.jp-study-card[data-jp-flippable="true"]');
    if (cardEl && !t.closest('button, a, input, textarea, select, details, summary, [data-jp-control], [data-jp-retype], ruby')) {
      var sel = '';
      try { sel = String(page.doc && page.doc.getSelection ? page.doc.getSelection() : ''); } catch (e) { sel = ''; }
      if (!sel || !sel.trim()) flip(page);
    }
  }

  function onSubmit(page, ev) {
    var form = ev.target && typeof ev.target.closest === 'function' ? ev.target.closest('[data-jp-retype]') : null;
    if (!form) return;
    ev.preventDefault();
    if (page.blocked) return;
    var input = form.querySelector('input');
    dispatch(page, { type: 'RETYPE_SUBMIT', typed: input ? input.value : '', elapsedMs: elapsed(page) });
  }

  function onPointerDown(page, ev) {
    var t = ev.target;
    if (ev.pointerType !== 'touch' || !t || typeof t.closest !== 'function' || !t.closest('.jp-study-card')) {
      page.swipe = null;
      return;
    }
    page.swipe = { x: ev.clientX, y: ev.clientY, t: Date.now() };
  }

  function onPointerUp(page, ev) {
    var s = page.swipe;
    page.swipe = null;
    if (!s) return;
    var sel = '';
    try { sel = String(page.doc.getSelection ? page.doc.getSelection() : ''); } catch (e) { sel = ''; }
    if (!swipeAllowed({ selectionText: sel, pointerType: ev.pointerType })) return;
    var gesture = classifySwipe(ev.clientX - s.x, ev.clientY - s.y, Date.now() - s.t);
    if (isBook(page, current(page))) {
      // grammar book: swipe left = next page, right = previous page
      if (gesture === 'LEFT') bookNext(page); else if (gesture === 'RIGHT') bookPrev(page);
      return;
    }
    var r = swipeRating(current(page), gesture);
    if (r) rate(page, r);
  }

  function onKey(page, ev) {
    if (ev.repeat) return;
    if (root.JpathDialog && root.JpathDialog.isOpen && root.JpathDialog.isOpen()) return;
    var f = page.flow;
    if (isReviewRun(f) && page.rv && !page.rv.off) return; // the review list has no card to flip or rate
    if (isBook(page, current(page)) && !isTyping(page.doc) && !(ev.ctrlKey || ev.metaKey || ev.altKey)) {
      if (ev.key === 'ArrowRight' || ev.key === 'Enter') { ev.preventDefault(); bookNext(page); return; }
      if (ev.key === 'ArrowLeft') { ev.preventDefault(); bookPrev(page); return; }
    }
    var act = keyAction(ev.key, { card: current(page), flipped: !!(f && f.flipped), flippedOnce: !!(f && f.flippedOnce),
      inputFocused: isTyping(page.doc), modifier: !!(ev.ctrlKey || ev.metaKey || ev.altKey),
      retypeDone: !!(f && f.retype && f.retype.done) });
    if (!act) return;
    ev.preventDefault();
    if (act.type === 'AUDIO') playCurrent(page);
    else if (act.type === 'FLIP') flip(page);
    else if (act.type === 'TOGGLE_FURIGANA') toggleFurigana(page);
    else if (act.type === 'RATE') rate(page, act.rating);
    else if (act.type === 'SUBMIT') next(page);
  }

  return { isReviewRun: isReviewRun, reviewListHtml: reviewListHtml, newRun: newRun, listHtml: listHtml, afterFlush: afterFlush, rebase: rebase, replayAction: replayAction,
    endState: endState, endHtml: endHtml, rejectedIds: rejectedIds, whenSaved: whenSaved, RATINGS: RATINGS, RATING_LABEL: RATING_LABEL, RATE_NOTE: RATE_NOTE, STEP_LABEL: STEP_LABEL, intervalLabel: intervalLabel,
    cardHtml: cardHtml, ratingButtonsHtml: ratingButtonsHtml, stepsHtml: stepsHtml, liveSteps: liveSteps, viewSteps: viewSteps,
    minutesText: minutesText, keyAction: keyAction,
    controlPatch: controlPatch, bindControls: bindControls, holdsCheck: holdsCheck, grammarRun: grammarRun, bookNavHtml: bookNavHtml, cardStepKey: cardStepKey, bumpSteps: bumpSteps, initFlow: initFlow, reduce: reduce, stepEffect: stepEffect,
    classifySwipe: classifySwipe, swipeAllowed: swipeAllowed, swipeRating: swipeRating, newCardEffect: newCardEffect,
    retypeMessage: retypeMessage, skipMessage: skipMessage, shouldShowSwipeHint: shouldShowSwipeHint,
    swipeHintHtml: swipeHintHtml, OFFLINE_TEXT: OFFLINE_TEXT, NEED_NETWORK_TEXT: NEED_NETWORK_TEXT,
    CHECK_NEEDS_NETWORK_TEXT: CHECK_NEEDS_NETWORK_TEXT, mountPage: mountPage };
});
