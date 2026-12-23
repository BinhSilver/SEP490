/* [JLAS-W0108] jpath-kana-stage.js — the kana stage at the start of the Từ vựng map (owner 18/11).
 *
 * A learner who chose "chưa biết chữ" learns kana first: Hiragana (basic, dakuten, yoon) then Katakana, cut into
 * the day's parts (rows per day follow free time and exam date). There is no kana tab any more: this block sits above
 * the Từ vựng map. Each part shows its kana, a "Học bằng flashcard" button (one private set per part in the team
 * flashcard) and one "Học hàng …" button per row (the row's kana plus the row check, ≥ 80%). A skip test per table
 * (20 random kana, ≥ 80%) skips Hiragana or Katakana. When the stage is done the block folds to one line and stays
 * open for review.
 *
 * GET  /api/learning/jlpt/kana-stage → {on, completed, rowsPerDay, hiraganaDone, katakanaDone, parts:[{index, status,
 *      script, rows, rowCodes, passedRows, items:[{code, label, reading}]}]}
 * POST /api/learning/jlpt/flashcards/open?tab=KANA&part=i → {url}
 * POST /api/learning/jlpt/sessions {tab:'KANA', mode:'BROWSE', startItemCode: rowCode} → {sessionId}
 * POST /api/learning/jlpt/week-skip/KANA/check?script=HIRAGANA|KATAKANA → {token}
 *
 * window.JpathKanaStage = { stageHtml(data, state), mount(el, opts) }
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathKanaStage = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt';
  var SCRIPT = { HIRAGANA: 'Hiragana', KATAKANA: 'Katakana' };
  var SKIP_TIP = '20 chữ ngẫu nhiên, đúng từ 16 chữ là bỏ qua cả bảng; chữ sai vào phần ôn hằng ngày';
  var STATUS = { DONE: 'Đã học', TODAY: 'Hôm nay', TODAY_DONE: 'Hôm nay', NEXT: 'Sắp tới' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function list(v) { return Array.isArray(v) ? v : []; }

  function partPanelHtml(p, noKana) {
    var passed = list(p.passedRows);
    var kana = list(p.items).map(function (it) {
      // owner 22/11: each kana cell opens "Luyện viết" again (as the old kana table did)
      var inner = '<span lang="ja">' + esc(it.label) + '</span><span class="jp-kstage__romaji">' + esc(it.reading) + '</span>';
      if (!it.code) return '<span class="jp-kstage__kana">' + inner + '</span>';
      return '<button type="button" class="jp-kstage__kana jp-kstage__kana--write" title="Bấm để luyện viết" data-jpath-writing="'
        + esc(JSON.stringify({ itemType: 'KANA', code: it.code })) + '">' + inner + '</button>';
    }).join('');
    var codes = list(p.items).filter(function (it) { return it.code; }).map(function (it) { return it.code; });
    // owner 18/12: write all, or pick the kana to write
    var writeBtn = codes.length && root && root.JpathWriting && root.JpathWriting.barHtml ? root.JpathWriting.barHtml('KANA', codes, { noTrigger: true }) : '';
    var rows = list(p.rowCodes).map(function (code, i) {
      var title = String(list(p.rows)[i] || code).replace(/^Hàng\s*/, '');
      var ok = passed.indexOf(code) >= 0;
      return '<button type="button" class="jp-btn jp-kstage__row" data-kstage-row="' + esc(code) + '">'
        + (ok ? 'Ôn hàng ' : 'Học hàng ') + '<span lang="ja">' + esc(title) + '</span></button>';
    }).join('');
    var moreRows = (writeBtn || rows || !noKana)
      ? '<details class="jp-kstage__more"><summary>Luyện từng hàng &amp; in bảng</summary><div class="jp-kstage__more-body">'
        + (noKana ? '' : '<a class="jp-link-btn" target="_blank" rel="noopener" href="/learning/jlpt/print?scope=PART&tab=KANA&part='
          + encodeURIComponent(p.index) + '">In cả phần</a>')
        + rows + '</div></details>'
      : '';
    return '<div class="jp-kstage__panel" data-write-scope id="jp-kstage-panel-' + esc(p.index) + '">'
      + (noKana || !writeBtn ? '' : writeBtn)
      + (noKana ? '' : '<div class="jp-kstage__kanas">' + kana + '</div>')
      + '<div class="jp-kstage__actions">'
      + '<button type="button" class="jp-btn jp-btn--primary" data-kstage-fc="' + esc(p.index) + '">Học bằng flashcard</button>'
      + (writeBtn && root.JpathWriting.triggerHtml ? root.JpathWriting.triggerHtml() : '')
      + '</div>'
      + moreRows
      + '<p class="jp-kstage__err" role="status" data-kstage-err></p></div>';
  }

  function partHtml(p, open) {
    var st = String(p.status || 'NEXT');
    var cls = st === 'DONE' ? 'done' : (st.indexOf('TODAY') === 0 ? 'today' : 'next');
    return '<li class="jp-kstage__part jp-kstage__part--' + cls + '">'
      + '<button type="button" class="jp-kstage__node" data-kstage-part="' + esc(p.index) + '" aria-expanded="' + open + '"' + (cls === 'today' ? ' data-kstage-today="true"' : '') + '>'
      + '<span class="jp-kstage__num">Phần ' + esc(p.index) + '</span>'
      + '<span class="jp-kstage__what">' + esc(SCRIPT[p.script] || p.script) + ' · <span lang="ja">'
      + esc(list(p.rows).join('・')) + '</span></span>'
      + '<span class="jp-kstage__state">' + esc(STATUS[st] || st) + '</span></button>'
      + '</li>';
  }

  var VOWELS = 'aiueo';
  function partClass(st) {
    st = String(st || 'NEXT');
    return st === 'DONE' ? 'done' : (st.indexOf('TODAY') === 0 ? 'today' : 'next');
  }

  /** owner 22/11: the gojūon board (columns a i u e o), one table per script; each cell opens Luyện viết. */
  function boardRows(parts) {
    var rows = [];
    var cur = null;
    var last = -1;
    parts.forEach(function (p) {
      list(p.items).forEach(function (it) {
        var r = String(it.reading || '').toLowerCase();
        var col = VOWELS.indexOf(r.charAt(r.length - 1));
        if (col < 0) { rows.push({ cells: [{ it: it, p: p }], solo: true }); cur = null; last = -1; return; }
        if (!cur || col <= last) { cur = { cells: [null, null, null, null, null] }; rows.push(cur); }
        cur.cells[col] = { it: it, p: p };
        last = col;
      });
    });
    return rows;
  }

  function cellHtml(c) {
    if (!c) return '<td class="jp-kboard__cell jp-kboard__cell--empty" aria-hidden="true"></td>';
    var it = c.it;
    var inner = '<span lang="ja">' + esc(it.label) + '</span><span class="jp-kstage__romaji">' + esc(it.reading) + '</span>';
    var cls = 'jp-kboard__cell jp-kboard__cell--' + partClass(c.p.status);
    if (!it.code) return '<td class="' + cls + '"><span class="jp-kboard__kana">' + inner + '</span></td>';
    return '<td class="' + cls + '"><button type="button" class="jp-kboard__kana" title="Luyện viết ' + esc(it.label)
      + '" data-jpath-writing="' + esc(JSON.stringify({ itemType: 'KANA', code: it.code })) + '">' + inner + '</button></td>';
  }

  function boardHtml(parts) {
    var byScript = {};
    var order = [];
    parts.forEach(function (p) {
      var k = p.script || 'HIRAGANA';
      if (!byScript[k]) { byScript[k] = []; order.push(k); }
      byScript[k].push(p);
    });
    return '<div class="jp-kboard">' + order.map(function (k) {
      var rows = boardRows(byScript[k]);
      if (!rows.length) return '';
      return '<table class="jp-kboard__table"><caption>' + esc(SCRIPT[k] || k) + '</caption><thead><tr>'
        + VOWELS.split('').map(function (v) { return '<th scope="col">' + v + '</th>'; }).join('') + '</tr></thead><tbody>'
        + rows.map(function (r) {
          if (r.solo) return '<tr>' + cellHtml(r.cells[0]) + '<td class="jp-kboard__cell jp-kboard__cell--empty" colspan="4" aria-hidden="true"></td></tr>';
          return '<tr>' + r.cells.map(cellHtml).join('') + '</tr>';
        }).join('') + '</tbody></table>';
    }).join('') + '</div>';
  }

  function isToday(p) { return String(p.status).indexOf('TODAY') === 0; }

  /** Header chip of the page: parts passed and the day's pace. */
  function summaryText(data) {
    var d = data || {};
    var parts = list(d.parts);
    if (d.completed) return 'Đã học xong ' + parts.length + ' phần';
    var done = parts.filter(function (p) { return p.status === 'DONE'; }).length;
    return done + '/' + parts.length + ' phần · ' + (d.rowsPerDay || 0) + ' hàng mỗi ngày';
  }

  /** Mockup trang-34: the chosen part (today's by default) beside the board.
   *  state: {open: part index shown, view: 'board' (default) | 'parts'}. */
  function stageHtml(data, state) {
    var d = data || {};
    var s = state || {};
    if (!d.on) return '';
    var parts = list(d.parts);
    var view = s.view === 'parts' ? 'parts' : 'board';
    var shown = parts.filter(function (p) { return String(s.open) === String(p.index); })[0]
      || parts.filter(isToday)[0] || parts[0];
    var skips = '';
    if (!d.hiraganaDone) skips += '<button type="button" class="jp-link-btn" data-kstage-skip="HIRAGANA">Tôi đã biết Hiragana</button>';
    if (!d.katakanaDone) skips += '<button type="button" class="jp-link-btn" data-kstage-skip="KATAKANA">Tôi đã biết Katakana</button>';
    var focus = shown ? '<section class="paper tape jp-kstage__focus jp-kstage__part--' + partClass(shown.status) + '">'
      + '<h2 class="jp-kstage__focus-title">' + (isToday(shown) && !d.todayDone ? 'Hôm nay · ' : '') + 'Phần ' + esc(shown.index) + ' · '
      + esc(SCRIPT[shown.script] || shown.script) + ' · <span lang="ja">' + esc(list(shown.rows).map(function (r) { return String(r).replace(/^Hàng\s*/, ''); }).join('・')) + '</span></h2>'
      + '<p class="jp-kstage__count">' + list(shown.items).length + ' chữ</p>' + partPanelHtml(shown) + '</section>' : '';
    var side = '<div class="jp-kstage__views jp-seg" role="group" aria-label="Cách xem">'
      + '<button type="button" class="jp-seg__btn" data-kstage-view="board" aria-pressed="' + (view === 'board') + '">Bảng chữ cái</button>'
      + '<button type="button" class="jp-seg__btn" data-kstage-view="parts" aria-pressed="' + (view === 'parts') + '">Theo từng phần</button></div>'
      + (view === 'board' ? boardHtml(parts.filter(function (p) { return !shown || p.script === shown.script; })) : '<ol class="jp-kstage__list">' + parts.map(function (p) {
        return partHtml(p, !!shown && String(shown.index) === String(p.index));
      }).join('') + '</ol>')
      + (skips ? '<div class="jp-kstage__skips">' + skips + '</div><p class="jp-kstage__tip">' + SKIP_TIP + '.</p>' : '')
      + '<p class="jp-kstage__err" role="status" data-kstage-skip-err></p>';
    return '<div class="jp-kstage">' + focus + '<aside class="jp-kstage__side">' + side + '</aside></div>';
  }

  function goCheck(token) {
    root.location.assign('/learning/jlpt/check/' + encodeURIComponent(token) + '?return=' + encodeURIComponent('/learning/jlpt/kana'));
  }

  function mount(el, opts) {
    if (!el) return null;
    var o = opts || {};
    var client = o.api || root.JpathApi;
    if (!client) return null;
    var seq = (el.__seq || 0) + 1;
    el.__seq = seq;
    el.__state = el.__state || {};

    function render() {
      var html = stageHtml(el.__data, el.__state);
      el.innerHTML = html;
      el.hidden = !html;
      if (root && root.JpathWriting && root.JpathWriting.wireBars) root.JpathWriting.wireBars(el);
    }

    if (!el.__bound) {
      el.__bound = true;
      el.addEventListener('click', function (ev) {
        var t = ev.target;
        if (!t || typeof t.closest !== 'function') return;
        var writeEl = t.closest('[data-jpath-writing]');
        if (writeEl && writeEl.getAttribute('data-jpath-writing-bound') !== '1' && root && root.JpathWriting && root.JpathWriting.bind) {
          root.JpathWriting.bind(writeEl);
          writeEl.click();
          return;
        }
        var node = t.closest('[data-kstage-part]');
        if (node) {
          el.__state.open = node.getAttribute('data-kstage-part');
          render();
          return;
        }
        var viewBtn = t.closest('[data-kstage-view]');
        if (viewBtn) {
          el.__state.view = viewBtn.getAttribute('data-kstage-view');
          render();
          return;
        }
        var fc = t.closest('[data-kstage-fc]');
        var row = t.closest('[data-kstage-row]');
        var skip = t.closest('[data-kstage-skip]');
        var btn = fc || row || skip;
        if (!btn) return;
        var errBox = skip ? el.querySelector('[data-kstage-skip-err]')
          : (btn.closest('.jp-kstage__panel') || el).querySelector('[data-kstage-err]');
        btn.disabled = true;
        btn.setAttribute('aria-busy', 'true');
        var call;
        if (fc) {
          call = client.send('POST', BASE + '/flashcards/open?tab=KANA&part=' + encodeURIComponent(fc.getAttribute('data-kstage-fc')))
            .then(function (set) {
              if (!set || !set.url) throw new Error('Chưa mở được bộ thẻ, thử lại sau ít phút');
              root.location.assign(set.url + '&back=' + encodeURIComponent(root.location.pathname + root.location.search));
            });
        } else if (row) {
          call = client.send('POST', BASE + '/sessions', { tab: 'KANA', mode: 'BROWSE', startItemCode: row.getAttribute('data-kstage-row') })
            .then(function (res) {
              var id = res && (res.sessionId != null ? res.sessionId : res.id);
              if (id == null) throw new Error('Chưa mở được hàng chữ này. Thử lại sau.');
              // QA 17/12 #7 (owner): finishing goes back to this part of the kana page, not Phần 1
              var panel = row.closest('.jp-kstage__panel');
              var pn = panel && /(\d+)$/.exec(panel.id || '');
              root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(id) + (pn ? '&part=' + pn[1] : ''));
            });
        } else {
          call = client.send('POST', BASE + '/week-skip/KANA/check?script=' + encodeURIComponent(skip.getAttribute('data-kstage-skip')))
            .then(function (res) {
              var token = res && (res.token || res.checkToken);
              if (!token) throw new Error('Chưa mở được bài kiểm tra. Thử lại sau.');
              goCheck(token);
            });
        }
        Promise.resolve(call).catch(function (e) {
          btn.disabled = false;
          btn.removeAttribute('aria-busy');
          if (errBox) errBox.textContent = (e && (e.code || e.status) && e.message) || 'Chưa làm được, thử lại sau.';
        });
      });
    }

    return Promise.resolve(client.get(BASE + '/kana-stage')).then(function (data) {
      if (el.__seq !== seq) return;
      el.__data = data;
      // QA 17/12 #7: ?item=<code> (back from a review session) opens the part holding that kana
      if (el.__state.item && data && data.parts) {
        var hit = data.parts.filter(function (p) {
          return (p.items || []).some(function (it) { return it.code === el.__state.item; })
            || (p.rowCodes || []).indexOf(el.__state.item) >= 0;
        })[0];
        if (hit) el.__state.open = String(hit.index);
        delete el.__state.item;
      }
      // no kana stage for this learner (goal chosen with kana already known): back to the map
      if (data && !data.on && root.location && root.location.replace) { root.location.replace('/learning?view=jlpt'); return; }
      render();
      if (o.onData) o.onData(data);
      // the server calls the first unfinished part TODAY even when today's lesson is done: then it is not "today"
      Promise.resolve(client.get(BASE + '/today/summary')).then(function (s) {
        if (el.__seq !== seq || !s || !s.allDone) return;
        data.todayDone = true;
        render();
      }, function () { /* the label stays */ });
    }, function (e) {
      if (el.__seq !== seq) return;
      el.hidden = false;
      el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">'
        + esc((e && (e.code || e.status) && e.message) || 'Không tải được phần chữ cái.') + '</p>';
    });
  }

  function mountPage(doc) {
    var el = doc && doc.querySelector && doc.querySelector('[data-jpath-kana-page]');
    if (!el) return;
    // [JLAS-W0108] C2: a station on the map opens the part it names, not today's part
    var part = /[?&]part=(\d+)/.exec((root.location && root.location.search) || '');
    if (part) el.__state = { open: part[1] };
    else {
      var item = /[?&]item=([^&]+)/.exec((root.location && root.location.search) || '');
      if (item) el.__state = { item: decodeURIComponent(item[1]) };
    }
    mount(el, { onData: function (data) {
      var chip = doc.querySelector('[data-role="kana-summary"]');
      if (chip) { chip.textContent = summaryText(data); chip.hidden = false; }
      if (root.CustomEvent) doc.dispatchEvent(new root.CustomEvent('jpath:rendered', { detail: { root: el } }));
    } });
  }
  if (root && root.document && typeof root.document.addEventListener === 'function' && typeof module === 'undefined') {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', function () { mountPage(root.document); });
    else mountPage(root.document);
  }

  return { stageHtml: stageHtml, summaryText: summaryText, mount: mount };
});
