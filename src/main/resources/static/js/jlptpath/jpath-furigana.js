/* [JLAS-W0108] jpath-furigana.js — furigana helpers of the JLPT path pages.
 *
 * Source text carries readings inline: 父親(ちちおや)は… . Only a kanji run (CJK, 々, ヶ) directly before a
 * parenthesis holding kana only becomes <ruby>; every other parenthesis stays literal. All output is HTML-escaped.
 *
 * window.JpathFurigana:
 *   toRuby(text)                          escaped HTML with <ruby>base<rt>reading</rt></ruby>; null → ''
 *   plain(text)                           text with the readings removed (not escaped)
 *   exampleHtml({ja, jaFurigana, vi})     .jp-ex-ja (jaFurigana, else ja) + .jp-ex-vi; missing parts are left out
 *   kanjiReadingHtml(reading, levelReadings)
 *                                         'ひと.つ' → 'ひと<span class="jp-okuri">つ</span>', leading/trailing '-' → '〜',
 *                                         wrapped in <b> when its hiragana form is one of levelReadings
 *   bindToggle(root, hiddenAll)           click on a ruby flips that one (jp-rt-flip); setAll(bool) sets
 *                                         jp-furigana-off on root. Returns {setAll(bool), isAllHidden()}.
 */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathFurigana = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function () {
  'use strict';

  var READING = /([㐀-鿿々ヶ]+)\(([ぁ-ゖァ-ヺー]+)\)/g;
  var KANJI_RUN = /[㐀-鿿々ヶ]+/g;
  var KANA_ONLY = /^[ぁ-ゖァ-ヺー]+$/;

  function esc(value) {
    if (value === null || value === undefined) return '';
    return String(value).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function normAlignChar(ch) {
    if (ch === '〜' || ch === '～' || ch === '~') return '~';
    var n = ch.normalize ? ch.normalize('NFKC') : ch;
    var c = n.charAt(0) || ch;
    var code = c.charCodeAt(0);
    return code >= 0x30A1 && code <= 0x30F6 ? String.fromCharCode(code - 0x60) : c;
  }

  function matchLiteral(lit, read, rpos) {
    var i = 0, j = rpos;
    while (i < lit.length) {
      if (/\s/.test(lit.charAt(i))) {
        i++;
        while (j < read.length && /\s/.test(read.charAt(j))) j++;
        continue;
      }
      while (j < read.length && /\s/.test(read.charAt(j))) j++;
      if (j >= read.length || normAlignChar(lit.charAt(i)) !== normAlignChar(read.charAt(j))) return -1;
      i++; j++;
    }
    return j;
  }

  /** Aligns expression + whole reading into per-Kanji `漢字(かな)` markup (e.g. 晩ご飯 + ばんごはん → 晩(ばん)ご飯(はん)). */
  function alignFurigana(expression, reading) {
    if (expression == null || reading == null) return null;
    var expr = String(expression).trim();
    var read = String(reading).trim();
    if (!expr || !read || expr === read || !/[㐀-鿿々ヶ]/.test(expr)) return null;
    if (normAlignChar(read.charAt(0)) === '~' && normAlignChar(expr.charAt(0)) !== '~') read = read.slice(1).trim();
    [';', '/', '／'].forEach(function (sep) {
      if (read.indexOf(sep) >= 0 && expr.indexOf(sep) < 0) read = read.slice(0, read.indexOf(sep)).trim();
    });
    if (!read) return null;
    var segs = [], last = 0, m;
    KANJI_RUN.lastIndex = 0;
    while ((m = KANJI_RUN.exec(expr)) !== null) {
      if (m.index > last) segs.push({ k: false, v: expr.slice(last, m.index) });
      segs.push({ k: true, v: m[0] });
      last = KANJI_RUN.lastIndex;
    }
    if (last < expr.length) segs.push({ k: false, v: expr.slice(last) });

    function solve(idx, rpos) {
      while (rpos < read.length && /\s/.test(read.charAt(rpos))) rpos++;
      if (idx === segs.length) return rpos === read.length ? '' : null;
      var seg = segs[idx];
      if (!seg.k) {
        var next = matchLiteral(seg.v, read, rpos);
        if (next < 0) {
          if (idx === segs.length - 1 && rpos === read.length && /^\s*[＜<（(\[〔〜～~]/.test(seg.v)) return seg.v;
          return null;
        }
        var restLit = solve(idx + 1, next);
        return restLit === null ? null : seg.v + restLit;
      }
      if (idx === segs.length - 1) {
        var tail = read.slice(rpos).trim();
        return KANA_ONLY.test(tail) ? seg.v + '(' + tail + ')' : null;
      }
      for (var end = rpos + 1; end <= read.length; end++) {
        var slice = read.slice(rpos, end).trim();
        if (!KANA_ONLY.test(slice)) continue;
        var restK = solve(idx + 1, end);
        if (restK !== null) return seg.v + '(' + slice + ')' + restK;
      }
      return null;
    }
    return solve(0, 0);
  }

  function toRuby(text) {
    if (text === null || text === undefined) return '';
    var s = String(text);
    var out = '';
    var last = 0;
    var m;
    READING.lastIndex = 0;
    while ((m = READING.exec(s)) !== null) {
      out += esc(s.slice(last, m.index)) + '<ruby>' + esc(m[1]) + '<rt>' + esc(m[2]) + '</rt></ruby>';
      last = READING.lastIndex;
    }
    return out + esc(s.slice(last));
  }

  function plain(text) {
    if (text === null || text === undefined) return '';
    return String(text).replace(READING, '$1');
  }

  function exampleHtml(example) {
    var e = example || {};
    var ja = e.jaFurigana != null && e.jaFurigana !== '' ? e.jaFurigana : e.ja;
    var html = '';
    if (ja != null && ja !== '') html += '<div class="jp-ex-ja">' + toRuby(ja) + '</div>';
    if (e.vi != null && e.vi !== '') html += '<div class="jp-ex-vi">' + esc(e.vi) + '</div>';
    return html;
  }

  function toHiragana(s) {
    return s.replace(/[ァ-ヶ]/g, function (c) { return String.fromCharCode(c.charCodeAt(0) - 0x60); });
  }

  function normalizeReading(s) {
    return toHiragana(String(s).normalize ? String(s).normalize('NFKC') : String(s)).replace(/[.\-〜]/g, '');
  }

  function kanjiReadingHtml(reading, levelReadings) {
    if (reading === null || reading === undefined || reading === '') return '';
    var r = String(reading);
    var lead = r.charAt(0) === '-';
    var trail = r.length > 1 && r.charAt(r.length - 1) === '-';
    var core = r.slice(lead ? 1 : 0, trail ? r.length - 1 : r.length);
    var dot = core.indexOf('.');
    var html = dot < 0 ? esc(core)
      : esc(core.slice(0, dot)) + '<span class="jp-okuri">' + esc(core.slice(dot + 1)) + '</span>';
    html = (lead ? '〜' : '') + html + (trail ? '〜' : '');
    var key = normalizeReading(r);
    var bold = Array.isArray(levelReadings) && levelReadings.some(function (x) {
      return x != null && normalizeReading(x) === key;
    });
    return bold ? '<b>' + html + '</b>' : html;
  }

  function bindToggle(rootEl, hiddenAll) {
    var hidden = !!hiddenAll;
    function setAll(value) {
      hidden = !!value;
      if (hidden) rootEl.classList.add('jp-furigana-off');
      else rootEl.classList.remove('jp-furigana-off');
    }
    rootEl.addEventListener('click', function (event) {
      var target = event && event.target;
      var ruby = target && typeof target.closest === 'function' ? target.closest('ruby') : null;
      if (ruby) ruby.classList.toggle('jp-rt-flip');
    });
    setAll(hidden);
    return { setAll: setAll, isAllHidden: function () { return hidden; } };
  }

  return { toRuby: toRuby, plain: plain, alignFurigana: alignFurigana, exampleHtml: exampleHtml,
    kanjiReadingHtml: kanjiReadingHtml, bindToggle: bindToggle, esc: esc };
});
