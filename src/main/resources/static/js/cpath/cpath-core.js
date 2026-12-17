/*
 * [JLAS-W0108] F70 (owner 12/11): "Bài nền" of the communication path — today's ~10 words and patterns taken from the
 * JLPT store, learnt right before today's situation, which uses them.
 *   GET  /api/learning/comm/core/lesson   items {code, kind VOCAB|GRAMMAR|KEIGO, ja, reading, romaji, meaningVi, note,
 *                                         audioUrl, example, options[4], done}
 *   POST /api/learning/comm/core/lesson   {answers:{code: meaning}} → each right answer = learnt (also on the JLPT path)
 *   GET  /api/learning/comm/core/check    ?check=1 — "Đã biết – ôn nhanh": items below the Smart Test level
 *   POST /api/learning/comm/core/check    ≥ 80 % → all of them count as known; otherwise they come in the lessons
 * Two phases per lesson: Học (cards) → Kiểm tra nhanh (pick the meaning); wrong items stay for "Học lại phần sai".
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.CpathCore = api;
  if (root && root.document && typeof module === 'undefined') {
    var start = function () { api.mount(root.document.getElementById('cpathCoreRoot')); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start);
    else start();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var KIND_LABEL = { VOCAB: 'Từ', GRAMMAR: 'Mẫu câu', KEIGO: 'Kính ngữ' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function selectedGoal(search) {
    var s = search != null ? search : String(root && root.location && root.location.search || '');
    var m = /(?:^|[?&])goal=([A-Z_]+)/.exec(s);
    return m ? decodeURIComponent(m[1]) : '';
  }

  function goalApiUrl(url, search) {
    var g = selectedGoal(search);
    if (!g || /(?:^|[?&])goal=/.test(url)) return url;
    return url + (url.indexOf('?') >= 0 ? '&' : '?') + 'goal=' + encodeURIComponent(g);
  }

  function pathHref(search) {
    var g = selectedGoal(search);
    return '/learning/comm/path' + (g ? '?goal=' + encodeURIComponent(g) : '');
  }

  /** "私(わたし)は" → ruby when furigana is on, plain text otherwise. */
  function ruby(text, on) {
    var s = String(text == null ? '' : text);
    var rx = /([㐀-鿿々〆ヶ]+)\(([ぁ-ゖァ-ヺー]+)\)/g;
    if (!on) return esc(s.replace(rx, '$1'));
    var out = '', last = 0, m;
    while ((m = rx.exec(s)) !== null) {
      out += esc(s.slice(last, m.index)) + '<ruby>' + esc(m[1]) + '<rt>' + esc(m[2]) + '</rt></ruby>';
      last = rx.lastIndex;
    }
    return out + esc(s.slice(last));
  }

  function romajiOf(text) {
    var S = root && root.CpathSituation;
    return S && typeof S.toRomaji === 'function' ? S.toRomaji(text) : '';
  }

  function speaker() {
    return '<svg viewBox="0 0 20 20" width="16" height="16" fill="none" aria-hidden="true">'
      + '<path d="M9.5 4.5L5.8 7.5H3.2v5h2.6l3.7 3v-11z" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"/>'
      + '<path d="M12.8 7.2a4 4 0 0 1 0 5.6M15 5.2a7 7 0 0 1 0 9.6" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>';
  }

  function playBtn(url, text, label) {
    return '<button type="button" class="cp-audio-btn" data-core-play="' + esc(url || '') + '" data-core-text="' + esc(text || '')
      + '" aria-label="' + esc(label || 'Nghe') + '">' + speaker() + '</button>';
  }

  /** Plain Japanese of an item for the voice (pattern notes such as "(Past)" dropped). */
  function spoken(item) {
    return String(item.ja || '').replace(/\([^)]*[A-Za-z][^)]*\)/g, '').replace(/[〜~]/g, '').trim();
  }

  function cardHtml(item, display) {
    var d = display || {};
    var reading = item.reading && item.reading !== item.ja ? item.reading : '';
    var rom = d.romaji ? (item.romaji || romajiOf(item.reading || item.ja)) : '';
    var ex = item.example;
    return '<li class="cp-core-card' + (item.done ? ' is-done' : '') + '"><div class="cp-core-card__word">'
      + '<div class="cp-core-card__head">'
      + '<span class="cp-core-card__kind cp-core-card__kind--' + esc(String(item.kind).toLowerCase()) + '">' + esc(KIND_LABEL[item.kind] || 'Mục') + '</span>'
      + (item.done ? '<span class="cp-core-card__done">Đã thuộc</span>' : '')
      + '</div>'
      + '<div class="cp-core-card__main">'
      + '<div class="cp-core-card__ja" lang="ja">' + ruby(item.ja, d.furigana !== false) + '</div>'
      + playBtn(item.audioUrl, spoken(item), 'Nghe ' + (item.ja || ''))
      + '</div>'
      + (d.furigana !== false && reading ? '<div class="cp-core-card__rd" lang="ja">' + esc(reading) + '</div>' : '')
      + (rom ? '<div class="cp-line__romaji">' + esc(rom) + '</div>' : '')
      + '<div class="cp-core-card__vi">' + esc(item.meaningVi) + '</div>'
      + (item.note ? '<div class="cp-core-card__note">' + esc(item.note) + '</div>' : '')
      + '</div>'
      + (ex && ex.ja ? '<div class="cp-core-card__ex">'
        + '<div class="cp-core-card__ex-ja" lang="ja"><span class="cp-core-card__ex-text">' + ruby(ex.furigana || ex.ja, d.furigana !== false) + '</span>'
        + playBtn(ex.audioUrl, ex.ja, 'Nghe câu ví dụ') + '</div>'
        + (d.romaji ? '<div class="cp-line__romaji">' + esc(romajiOf(ex.furigana || ex.ja)) + '</div>' : '')
        + (d.translation !== false && ex.vi ? '<div class="cp-core-card__ex-vi">' + esc(ex.vi) + '</div>' : '')
        + '</div>' : '')
      + '</li>';
  }

  function quizHtml(q, index, total, picked, display) {
    var d = display || {};
    return '<section class="jp-card cp-core-quiz" aria-labelledby="cpCoreQ">'
      + '<div class="cp-core-quiz__top"><p class="cp-core-quiz__count">Câu <b>' + (index + 1) + '</b>/' + total + ' · chọn nghĩa đúng</p>'
      + '<div class="cp-core-quiz__bar" aria-hidden="true"><span style="width:' + Math.round((index + 1) * 100 / Math.max(1, total)) + '%"></span></div></div>'
      + '<div class="cp-core-card__main"><div id="cpCoreQ" class="cp-core-card__ja" lang="ja">' + ruby(q.ja, d.furigana !== false) + '</div>'
      + playBtn(q.audioUrl, spoken(q), 'Nghe') + '</div>'
      + (d.romaji ? '<div class="cp-line__romaji">' + esc(q.romaji || romajiOf(q.reading || q.ja)) + '</div>' : '')
      + '<div class="cp-core-quiz__opts" role="group" aria-label="Các nghĩa">'
      + (q.options || []).map(function (o, i) {
        return '<button type="button" class="cp-core-opt' + (picked === o ? ' is-picked' : '') + '" data-core-pick="' + i + '"><span class="cp-core-opt__key" aria-hidden="true">' + 'ABCDEF'.charAt(i) + '</span><span class="cp-core-opt__text">' + esc(o) + '</span></button>';
      }).join('')
      + '</div></section>';
  }

  function resultHtml(res, items, isCheck, answers) {
    var byCode = {};
    (items || []).forEach(function (x) { byCode[x.code] = x; });
    var wrong = (res.results || []).filter(function (r) { return !r.correct; });
    var head;
    if (res.practice) {
      head = '<h2>Ôn lại: đúng ' + res.correct + '/' + res.total + '</h2><p>Chỉ để nhớ lại, tiến độ đã học vẫn giữ nguyên.</p>';
    } else if (isCheck) {
      head = res.passed
        ? '<h2>Đạt ' + res.score + '% — phần đã biết được tính là đã thuộc</h2><p>Bạn không cần học lại các mục này trong bài nền.</p>'
        : '<h2>' + res.score + '% — chưa đạt ' + res.pass + '%</h2><p>Các mục này sẽ được xếp vào bài nền hằng ngày để ôn lại.</p>';
    } else {
      head = res.lessonDone
        ? '<h2>Xong bài nền hôm nay</h2><p>Đúng ' + res.correct + '/' + res.total + '. Các mục này cũng được tính bên lộ trình JLPT.</p>'
        : '<h2>Đúng ' + res.correct + '/' + res.total + '</h2><p>Còn ' + wrong.length + ' mục chưa thuộc. Xem lại rồi kiểm tra lại nhé.</p>';
    }
    var pct = res.total ? Math.round((res.correct || 0) * 100 / res.total) : (res.score || 0);
    var good = isCheck ? !!res.passed : (res.lessonDone || !wrong.length);
    return '<section class="jp-card cp-core-result' + (good ? ' is-good' : ' is-retry') + '" role="status">'
      + '<div class="cp-core-result__head"><div class="cp-core-result__ring" style="--p:' + (isCheck ? res.score : pct) + '" aria-hidden="true"><span>'
      + (isCheck ? res.score : pct) + '%</span></div><div class="cp-core-result__text">' + head + '</div></div>'
      + (wrong.length ? '<p class="cp-core-result__sub">Mục cần xem lại</p>' : '')
      + (wrong.length ? '<ul class="cp-core-wrong">' + wrong.map(function (r) {
        var it = byCode[r.code] || {};
        var aiSlot = it.ja && r.answer
          ? '<div class="jp-ai-slot" data-jpath-ai-explain="' + esc(JSON.stringify({
            source: 'CPATH_CORE',
            prompt: 'Chọn nghĩa tiếng Việt đúng cho: ' + it.ja,
            options: it.options || [],
            userAnswer: answers && answers[r.code] || '',
            correctAnswer: r.answer
          })) + '"></div>' : '';
        return '<li class="cp-core-wrong__item"><div class="cp-core-wrong__row"><span class="cp-core-wrong__ja" lang="ja">' + esc(it.ja || r.code) + '</span>'
          + '<span class="cp-core-wrong__vi">' + esc(r.answer) + '</span></div>' + aiSlot + '</li>';
      }).join('') + '</ul>' : '')
      + '<div class="cp-settings__actions cp-core-result__actions">'
      + (res.practice ? '<button type="button" class="cp-btn-primary" data-core-review>Xem lại thẻ</button>' : '')
      + (!isCheck && !res.lessonDone ? '<button type="button" class="cp-btn-primary" data-core-again>Học lại phần sai</button>' : '')
      + '<a class="' + (!res.practice && (isCheck || res.lessonDone) ? 'cp-btn-primary' : 'cp-btn-ghost') + '" href="' + esc(pathHref()) + '">Về lộ trình — học tình huống hôm nay</a>'
      + '</div></section>';
  }

  /** Items still to check: not done yet (all of them in the known check). */
  function pending(items) { return (items || []).filter(function (x) { return !x.done; }); }

  /** Owner 17/11: every quiz attempt asks in a new random order, options shuffled too. Answers stay keyed by item
   *  code and checked by meaning, so grading and progress do not depend on the order. */
  function shuffled(list, rnd) {
    var a = (list || []).slice();
    var r = rnd || Math.random;
    for (var i = a.length - 1; i > 0; i--) { var j = Math.floor(r() * (i + 1)); var t = a[i]; a[i] = a[j]; a[j] = t; }
    return a;
  }
  function quizOrder(list, rnd) {
    return shuffled(list, rnd).map(function (q) {
      var c = {}; for (var k in q) if (Object.prototype.hasOwnProperty.call(q, k)) c[k] = q[k];
      if (Array.isArray(q.options)) c.options = shuffled(q.options, rnd);
      return c;
    });
  }

  function mount(el, deps) {
    if (!el || !root.JpathApi) return;
    var d = deps || {};
    var search = d.search != null ? d.search : String(root.location && root.location.search || '');
    var isCheck = /[?&]check=1/.test(search);
    var backHref = pathHref(search);
    if (root.document && typeof root.document.querySelector === 'function' && selectedGoal(search)) {
      var backEl = root.document.querySelector('.jp-back[href^="/learning/comm/path"]');
      if (backEl && backEl.setAttribute) backEl.setAttribute('href', backHref);
    }
    var data = null, phase = 'learn', qi = 0, answers = {}, result = null, busy = false, quiz = null, learned = null;
    var A = root.CpathAudio;

    function stateHtml(kind, title, text) {
      var fox = kind === 'rest' ? 'resting' : 'celebrate';
      return '<section class="sk-state sk-state--' + kind + '" role="status">'
        + '<img class="sk-state__fox" src="/images/mascots/fox/kitsu-' + fox + '-30-128.webp" alt="" width="128" height="128">'
        + '<h2 class="sk-state__title">' + title + '</h2><p class="sk-state__text">' + text + '</p>'
        + '<a class="cp-btn-primary sk-state__btn" href="' + esc(backHref) + '">Về lộ trình</a>'
        + (isCheck ? '' : '<button type="button" class="sk-state__alt" data-core-review>Ôn lại bài đã học</button>')
        + '</section>';
    }

    /** Owner 15/12: the learned items, ten a page, with an optional quiz that saves nothing. */
    function reviewHtml() {
      var head = '<header class="jp-page-head"><h1 class="jp-page-head__title">Ôn lại bài đã học</h1>'
        + '<p class="jp-page-head__lede">' + (learned.total ? learned.total + ' mục đã thuộc, mục mới nhất ở trước.' : 'Chưa có mục nào đã thuộc.') + '</p></header>';
      var display = learned.display || {};
      var pager = learned.pages > 1
        ? '<nav class="sk-pager" aria-label="Trang ôn lại"><button type="button" class="cp-btn-ghost" data-core-page="' + (learned.page - 1) + '"' + (learned.page ? '' : ' disabled') + '>Trước</button>'
          + '<span>' + (learned.page + 1) + '/' + learned.pages + '</span>'
          + '<button type="button" class="cp-btn-ghost" data-core-page="' + (learned.page + 1) + '"' + (learned.page + 1 < learned.pages ? '' : ' disabled') + '>Sau</button></nav>'
        : '';
      return head + '<ul class="cp-core-cards">' + (learned.items || []).map(function (x) { return cardHtml(x, display); }).join('') + '</ul>' + pager
        + '<div class="cp-settings__actions">'
        + ((learned.items || []).length ? '<button type="button" class="cp-btn-primary" data-core-practice>Kiểm tra lại ' + learned.items.length + ' mục này</button>' : '')
        + '<a class="cp-btn-ghost" href="' + esc(backHref) + '">Về lộ trình</a></div>';
    }

    function loadLearned(page) {
      var url = goalApiUrl('/api/learning/comm/core/learned?page=' + page, search);
      root.JpathApi.get(url).then(function (x) {
        learned = x || { items: [], pages: 1, page: 0, total: 0 };
        quiz = null; phase = 'review';
        if (A) A.fromDisplay(learned.display);
        render();
        if (el.scrollIntoView) el.scrollIntoView({ block: 'start' });
      }).catch(function (e) {
        el.insertAdjacentHTML('beforeend', '<p class="jp-alert" role="alert">' + esc(e && (e.code || e.status) && e.message || 'Chưa tải được bài đã học.') + '</p>');
      });
    }

    function header() {
      var title = isCheck ? 'Đã biết – ôn nhanh' : 'Bài nền hôm nay';
      var lede = isCheck
        ? 'Các mục dưới trình độ ' + esc(data.level || '') + ' của bạn. Đạt ' + esc(data.pass) + '% thì không phải học lại.'
        : ((data.items || []).length ? 'Học ' + data.items.length + ' mục trước, rồi vào tình huống hôm nay dùng đúng các mục này.' : '')
          + (data.depthLabel ? ' Độ sâu: ' + esc(data.depthLabel) + '.' : '');
      return '<header class="jp-page-head"><h1 class="jp-page-head__title">' + title + '</h1>'
        + '<p class="jp-page-head__lede">' + lede + '</p></header>'; // owner 10/12: speed lives in Cài đặt (mockup trang-26)
    }

    function render() {
      if (!data) return;
      if (phase === 'review') { el.innerHTML = reviewHtml(); return; }
      var display = data.display || {};
      if (learned && quiz && phase === 'quiz') {
        el.innerHTML = quizHtml(quiz[qi], qi, quiz.length, answers[quiz[qi].code], display) + '<div class="cp-settings__actions">'
          + (qi > 0 ? '<button type="button" class="cp-btn-ghost" data-core-prev>Câu trước</button>' : '')
          + '<button type="button" class="cp-btn-ghost" data-core-review>Xem lại thẻ</button>'
          + '<button type="button" class="cp-btn-primary" data-core-next' + (answers[quiz[qi].code] == null ? ' disabled' : '') + '>'
          + (qi + 1 < quiz.length ? 'Câu tiếp' : 'Xem kết quả') + '</button></div>';
        return;
      }
      if (learned && result && result.practice && phase === 'result') { el.innerHTML = resultHtml(result, quiz, false, answers); return; }
      var items = isCheck ? (data.questions || []) : (data.items || []);
      if (!items.length) {
        el.innerHTML = header() + (isCheck
          ? stateHtml('done', 'Không còn gì cần ôn', 'Không còn mục nào cần kiểm tra.')
          : data.restDay ? stateHtml('rest', 'Hôm nay nghỉ', 'Hôm nay là ngày nghỉ, không có bài nền.')
          : stateHtml('done', 'Học hết rồi!', 'Bạn đã học hết bài nền ở độ sâu này. Đổi độ sâu trong Cài đặt nếu muốn học thêm.'));
        return;
      }
      if (phase === 'result' && result) {
        el.innerHTML = header() + resultHtml(result, items, isCheck, answers);
        return;
      }
      var todo = phase === 'quiz' && quiz ? quiz : (isCheck ? items : pending(items));
      if (!isCheck && data.done) {
        el.innerHTML = header() + stateHtml('done', 'Bài nền hôm nay đã xong', 'Bạn có thể xem lại thẻ bên dưới hoặc vào tình huống hôm nay.')
          + '<ul class="cp-core-cards">' + items.map(function (x) { return cardHtml(x, display); }).join('') + '</ul>';
        return;
      }
      if (phase === 'learn' && !isCheck) {
        el.innerHTML = header() + '<ul class="cp-core-cards">' + todo.map(function (x) { return cardHtml(x, display); }).join('') + '</ul>'
          + '<div class="cp-settings__actions"><button type="button" class="cp-btn-primary jp-btn--check" data-core-quiz>Kiểm tra nhanh (' + todo.length + ' câu)</button>'
          + '<button type="button" class="sk-state__alt" data-core-review>Ôn lại bài đã học</button></div>';
        return;
      }
      var q = todo[qi];
      el.innerHTML = header() + quizHtml(q, qi, todo.length, answers[q.code], display)
        + '<div class="cp-settings__actions cp-core-quiz__actions">'
        + (qi > 0 ? '<button type="button" class="cp-btn-ghost" data-core-prev>Câu trước</button>' : '')
        + (!isCheck ? '<button type="button" class="cp-btn-ghost" data-core-back>Xem lại thẻ</button>' : '')
        + '<button type="button" class="cp-btn-primary" data-core-next' + (answers[q.code] == null || busy ? ' disabled' : '') + '>'
        + (qi + 1 < todo.length ? 'Câu tiếp' : 'Nộp bài') + '</button></div>';
    }

    function submit() {
      busy = true; render();
      var url = goalApiUrl(isCheck ? '/api/learning/comm/core/check' : '/api/learning/comm/core/lesson', search);
      Promise.resolve(root.JpathApi.send('POST', url, { answers: answers })).then(function (r) {
        busy = false; result = r || {}; phase = 'result'; render();
      }).catch(function (e) {
        busy = false; render();
        el.insertAdjacentHTML('beforeend', '<p class="jp-alert" role="alert">' + esc(e && (e.code || e.status) && e.message || 'Chưa nộp được bài.') + '</p>');
      });
    }


    // bug 108 (I4): today's plan is made by one POST; the GETs below only read. A failed plan never blocks the page.
    function planToday() {
      if (!root.JpathApi || !root.JpathApi.send) return Promise.resolve(null);
      return Promise.resolve(root.JpathApi.send('POST', goalApiUrl('/api/learning/comm/today/plan', search), {})).catch(function () { return null; });
    }

    function load() {
      var url = goalApiUrl(isCheck ? '/api/learning/comm/core/check' : '/api/learning/comm/core/lesson', search);
      (isCheck ? Promise.resolve(null) : planToday()).then(function () { return root.JpathApi.get(url); }).then(function (x) {
        data = x || {}; phase = isCheck ? 'quiz' : 'learn'; qi = 0; answers = {}; result = null;
        quiz = isCheck ? quizOrder(data.questions) : null;
        if (A) A.fromDisplay(data.display);
        render();
      }).catch(function (e) {
        el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">' + esc(e && (e.code || e.status) && e.message || 'Chưa tải được bài nền.')
          + ' <a class="cp-btn-ghost" href="' + esc(backHref) + '">Về lộ trình</a></p>';
      });
    }

    if (A) A.bind(el, A.saveToServer);
    el.addEventListener('click', function (ev) {
      var t = ev.target;
      var play = t.closest && t.closest('[data-core-play]');
      if (play) {
        if (A) A.play(play.getAttribute('data-core-play'), play.getAttribute('data-core-text'));
        return;
      }
      var items = quiz || (isCheck ? (data && data.questions || []) : pending(data && data.items));
      var pageBtn = t.closest('[data-core-page]');
      if (pageBtn) { loadLearned(Number(pageBtn.getAttribute('data-core-page'))); return; }
      if (t.closest('[data-core-review]')) { loadLearned(learned ? learned.page : 0); return; }
      if (t.closest('[data-core-practice]')) { phase = 'quiz'; qi = 0; answers = {}; result = null; quiz = quizOrder(learned.items); render(); return; }
      if (t.closest('[data-core-quiz]')) { phase = 'quiz'; qi = 0; answers = {}; quiz = quizOrder(pending(data && data.items)); render(); return; }
      if (t.closest('[data-core-back]')) { phase = 'learn'; render(); return; }
      if (t.closest('[data-core-prev]')) { qi = Math.max(0, qi - 1); render(); return; }
      var pick = t.closest('[data-core-pick]');
      if (pick) {
        var q = items[qi];
        answers[q.code] = q.options[Number(pick.getAttribute('data-core-pick'))];
        render();
        return;
      }
      if (t.closest('[data-core-next]')) {
        if (qi + 1 < items.length) { qi++; render(); return; }
        if (!learned || phase !== 'quiz') { submit(); return; }
        var graded = items.map(function (x) { return { code: x.code, correct: answers[x.code] === x.meaningVi, answer: x.meaningVi }; });
        result = { practice: true, lessonDone: true, total: graded.length, correct: graded.filter(function (g) { return g.correct; }).length, results: graded };
        phase = 'result'; render();
        return;
      }
      if (t.closest('[data-core-again]')) load();
    });
    load();
  }

  return { shuffled: shuffled, quizOrder: quizOrder, ruby: ruby, cardHtml: cardHtml, quizHtml: quizHtml, resultHtml: resultHtml, pending: pending, spoken: spoken, mount: mount };
});
