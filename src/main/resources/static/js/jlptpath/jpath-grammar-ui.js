(function (root) {
  'use strict';
  var display = root.JpathDisplay || (typeof require === 'function' ? require('./jpath-display.js') : null);
  function esc(v) { return display.esc(v); }
  function has(v) { return v != null && v !== ''; }

  var UNIT = /^(V|N|O|S|A-?い|A-?な|A)(\d?)(?:-(ない|ます|よう|たい|て|た|る|ば))?/;
  function splitTop(text) {
    var out = [], depth = 0, cur = '';
    String(text || '').split('').forEach(function (ch) {
      if (ch === '(' || ch === '（') depth++;
      if (ch === ')' || ch === '）') depth = Math.max(0, depth - 1);
      if ((ch === '+' || ch === '＋') && depth === 0) { out.push(cur); cur = ''; } else cur += ch;
    });
    out.push(cur);
    return out.map(function (t) { return t.trim(); }).filter(has);
  }
  var LATIN = /[A-Za-zÀ-ỹ]/;
  function parseUnitText(text) {
    var rest = String(text).trim(), units = [];
    for (;;) {
      var m = UNIT.exec(rest);
      if (!m) break;
      units.push(m[0]);
      rest = rest.slice(m[0].length);
      var sep = /^\s*[\/・]\s*/.exec(rest);
      if (sep && UNIT.test(rest.slice(sep[0].length))) { rest = rest.slice(sep[0].length); continue; }
      break;
    }
    return { units: units, rest: rest };
  }
  function parsePart(part) {
    var u = parseUnitText(part), rest = u.rest;
    var nm = /^\s*[(（]([^)）]*)[)）]/.exec(rest);
    if (nm) { rest = rest.slice(nm[0].length); }
    rest = rest.replace(/^\s*[\/・]\s*/, '').trim();
    var tail = /\s*[(（]([^)）]*)[)）]\s*$/.exec(rest);
    if (tail && /[ぁ-ゖァ-ヺ一-龯]/.test(rest.slice(0, tail.index))) {
      rest = rest.slice(0, tail.index).trim();
    }
    var ja = '', plain = '';
    if (rest) {
      if (/^(普通形|ふつうけい)$/.test(rest)) plain = 'Thể thường';
      else if (LATIN.test(rest)) { if (!u.units.length) plain = rest; }
      else if (/[ぁ-ゖァ-ヺー一-龯〜]/.test(rest)) ja = rest;
      else if (!u.units.length) plain = rest;
    }
    return { units: u.units, ja: ja, plain: plain };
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
  function grammarChipsHtml(text) {
    if (!has(text)) return '';
    var n = 0, chips = [];
    splitTop(text).forEach(function (p) {
      var group = [];
      partAlternatives(p).forEach(function (alt) {
        var r = parsePart(alt), html = '';
        var slot = r.units.length ? r.units.join(' / ') : r.plain;
        if (slot) {
          html += '<span class="jp-chip jp-chip--slot"><b class="jp-slot__code">' + esc(slot) + '</b></span>';
        }
        if (r.ja) {
          n += 1;
          html += '<span class="jp-chip jp-chip--ja jp-ja jp-gr-c' + (((n - 1) % 3) + 1) + '">' + esc(r.ja) + '</span>';
        }
        if (html) group.push(html);
      });
      // owner 18/12: alternatives of one slot stack vertically
      if (group.length) chips.push(group.length > 1 ? '<span class="jp-gr-alt" role="group" aria-label="Một trong các dạng">'
        + group.map(function (g) { return '<span class="jp-gr-alt__row">' + g + '</span>'; }).join('') + '</span>' : group[0]);
    });
    return '<div class="jp-study-formula jp-gr-formula"><div class="jp-study-chips">'
      + chips.join('<span class="jp-study-plus" aria-hidden="true">+</span>') + '</div></div>';
  }
  function tintPattern(html, parts) {
    // grammarParts returns kana only. Prefer the longest match and never re-mark its contents.
    var keys = parts.filter(function (k) { return k.length >= 2; }).sort(function (a, b) { return b.length - a.length; });
    if (!keys.length) return html;
    var pattern = new RegExp(keys.join('|'), 'g');
    return String(html).split(/(<[^>]+>)/).map(function (seg) {
      if (!seg || seg.charAt(0) === '<') return seg;
      return seg.replace(pattern, function (k) {
        return '<mark class="jp-gr-mark jp-gr-c' + ((parts.indexOf(k) % 3) + 1) + '">' + k + '</mark>';
      });
    }).join('');
  }
  function usagePoints(text) {
    if (!has(text)) return '';
    var pts = String(text).split(/(?<=[.。])\s+/).map(function (t) { return t.trim(); }).filter(has);
    if (pts.length < 2) return '<p class="jp-gr-usage">' + esc(text) + '</p>';
    return '<ul class="jp-gr-usage">' + pts.map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') + '</ul>';
  }
  function noteHtml(nuance) {
    return has(nuance) ? '<aside class="jp-gr-note"><span class="jp-gr-note__tag">Lưu ý</span><p>' + esc(nuance) + '</p></aside>' : '';
  }
  function aiHtml(g) {
    var aiData = display.dataJson({ code: g.code, pattern: g.pattern, meaning: g.meaning || '',
      formation: g.formation || '', level: g.level || '',
      existing: (Array.isArray(g.examples) ? g.examples : []).filter(Boolean).map(function (e) { return e.ja; }).filter(has) });
    return '<div class="jp-gr-ai" data-jp-gr-ai="' + aiData + '"><div class="jp-gr-ai__list"></div>'
      + '<button type="button" class="jp-btn jp-gr-ai__btn" data-jp-gr-ai-btn><svg viewBox="0 0 20 20" width="16" height="16" aria-hidden="true">'
      + '<path d="M10 2l1.8 5.2L17 9l-5.2 1.8L10 16l-1.8-5.2L3 9l5.2-1.8L10 2z" fill="currentColor"/></svg>'
      + '<span>Thêm ví dụ &amp; mẹo từ AI</span></button><p class="jp-gr-ai__note" role="status"></p></div>';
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
        return '<div class="jp-ex jp-ex--ai jp-example"><span class="jp-gr-ai__tag">AI</span>'
          + tintPattern('<div class="jp-ex-ja jp-ja">' + esc(e.ja) + '</div>', parts)
          + (has(e.reading) ? '<div class="jp-ex-reading jp-ja">' + esc(e.reading) + '</div>' : '')
          + '<div class="jp-ex-vi">' + esc(e.vi) + '</div></div>';
      }).join(''));
      if (res && res.tipVi) {
        box.querySelector('.jp-gr-ai__list').insertAdjacentHTML('beforeend', '<aside class="jp-gr-tip"><span class="jp-gr-tip__tag">Mẹo</span><p>'
          + esc(res.tipVi) + '</p></aside>');
      }
      note.textContent = (res && res.chargeNote) || '';
      btn.removeAttribute('aria-busy');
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

  var api = { grammarChipsHtml: grammarChipsHtml, grammarParts: grammarParts, tintPattern: tintPattern,
    usagePoints: usagePoints, noteHtml: noteHtml, aiHtml: aiHtml };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.JpathGrammarUI = api;
})(typeof window !== 'undefined' ? window : globalThis);
