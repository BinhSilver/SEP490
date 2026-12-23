/* [JLAS-W0108] jpath-entry-offer.js — owner 02/12: "Tạo lộ trình học" on the Smart Test result first shows what the
 * learner is weak at and what KotsuKotsu suggests, in a short dialog. "Đồng ý" takes the suggestion; "Không" asks for
 * a short commitment. Both answers go to PUT /api/learning/jlpt/entry-consent, then the confirm page opens.
 * Few words on purpose (owner: "ít chữ, đừng ngộp").
 *
 * window.JpathEntryOffer = { offerOf(view), weakLine(offer), commitLines(offer), consentBody(offer, agree), show(doc, opts) }
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathEntryOffer = api;
})(typeof window !== 'undefined' ? window : null, function (root) {
  'use strict';

  var NAMES = { VOCAB: 'Từ vựng', KANJI: 'Kanji', GRAMMAR: 'Ngữ pháp' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  /** What to ask, from GET /api/learning/jlpt/confirmation; null when there is nothing to ask. */
  function offerOf(view) {
    var v = view || {};
    var d = v.entryDecision || {};
    if (d.requiresCompletion) return null;
    var lowerFirst = !!d.keepTargetOffered;
    var readWeak = v.readingScore != null && v.readingScore < 50;
    var listenWeak = v.listeningScore != null && v.listeningScore < 50;
    var extraDay = readWeak || listenWeak;
    if (!lowerFirst && !extraDay) return null;
    var weak = (d.weakSkills || []).map(function (k) { return NAMES[k] || k; });
    if (readWeak) weak.push('Đọc');
    if (listenWeak) weak.push('Nghe');
    return {
      weak: weak, lowerFirst: lowerFirst, extraDay: extraDay,
      lower: d.reinforcementLevel || '', next: d.nextLevel || '',
      answered: (!lowerFirst || v.reinforcementConsent != null) && (!extraDay || v.extraSkillDayConsent != null)
    };
  }

  function weakLine(o) { return o.weak.length ? 'Bạn còn yếu: ' + o.weak.join(', ') + '.' : ''; }

  function suggestLines(o) {
    var out = [];
    if (o.lowerFirst) out.push('Nên học ' + o.lower + ' trước, rồi lên ' + o.next + '.');
    if (o.extraDay) out.push('Thêm 1 buổi luyện Đọc·Nghe mỗi tuần.');
    return out;
  }

  function commitLines(o) {
    var out = [];
    if (o.lowerFirst) {
      out.push('Tuần đầu làm Khởi động cả 3 kỹ năng nền ' + o.lower + '.');
      out.push('Mỗi ngày học bớt mục mới cho đến khi đạt.');
    }
    if (o.extraDay) out.push('Tự luyện Đọc·Nghe trong các ngày kỹ năng.');
    return out;
  }

  /** reinforcement=true means "học cấp liền trên"; extraSkillDay=true means the extra Đọc·Nghe day. */
  function consentBody(o, attemptId, agree) {
    var body = { assessmentAttemptId: attemptId };
    if (o.lowerFirst) body.reinforcement = !agree;
    if (o.extraDay) body.extraSkillDay = !!agree;
    return body;
  }

  // team UI standard: colours only from the shared tokens (app.css), weights 400/500/600
  var STYLE = '.jeo-back{position:fixed;inset:0;z-index:2000;display:flex;align-items:center;justify-content:center;padding:16px;'
    + 'background:color-mix(in srgb,var(--color-on-surface) 45%,transparent)}'
    + '.jeo{background:var(--color-surface-lowest);color:var(--color-on-surface);border:1px solid var(--color-outline-variant);'
    + 'border-radius:16px;max-width:420px;width:100%;padding:22px 22px 18px;'
    + 'box-shadow:0 12px 40px color-mix(in srgb,var(--color-on-surface) 20%,transparent)}'
    + '.jeo h2{margin:0 0 10px;font-size:1.15rem;font-weight:600}.jeo p{margin:0 0 6px;line-height:1.5}'
    + '.jeo__weak{color:var(--color-error);font-weight:500}.jeo ul{margin:4px 0 0;padding-left:20px;line-height:1.6}'
    + '.jeo__row{display:flex;gap:10px;flex-wrap:wrap;margin-top:16px}.jeo__row button{flex:1 1 140px;min-height:44px;'
    + 'border-radius:999px;font:inherit;font-weight:500;cursor:pointer;border:1px solid var(--color-primary);'
    + 'background:transparent;color:var(--color-primary)}.jeo__row button.is-main{background:var(--color-primary);color:var(--color-on-primary)}'
    + '.jeo__row button:disabled{opacity:.6;cursor:default}.jeo__err{color:var(--color-error);margin-top:8px}';

  function ensureStyle(doc) {
    if (doc.getElementById('jeo-style')) return;
    var s = doc.createElement('style');
    s.id = 'jeo-style';
    s.textContent = STYLE;
    doc.head.appendChild(s);
  }

  function stepOne(o) {
    return '<h2 id="jeo-title">Đề xuất cho bạn</h2>'
      + (o.weak.length ? '<p class="jeo__weak">' + esc(weakLine(o)) + '</p>' : '')
      + suggestLines(o).map(function (l) { return '<p>' + esc(l) + '</p>'; }).join('')
      + '<div class="jeo__row"><button type="button" class="is-main" data-jeo="agree">Đồng ý</button>'
      + '<button type="button" data-jeo="decline">' + esc(o.lowerFirst ? 'Bắt đầu ở ' + o.next : 'Không cần') + '</button></div>';
  }

  function stepTwo(o) {
    return '<h2 id="jeo-title">Cam kết của bạn</h2><ul>'
      + commitLines(o).map(function (l) { return '<li>' + esc(l) + '</li>'; }).join('') + '</ul>'
      + '<div class="jeo__row"><button type="button" class="is-main" data-jeo="commit">Tôi cam kết</button>'
      + '<button type="button" data-jeo="back">Quay lại</button></div>';
  }

  /** opts: { offer, attemptId, send(body) → Promise, done() } */
  function show(doc, opts) {
    ensureStyle(doc);
    var back = doc.createElement('div');
    back.className = 'jeo-back';
    back.innerHTML = '<div class="jeo" role="dialog" aria-modal="true" aria-labelledby="jeo-title" tabindex="-1"></div>';
    var panel = back.firstChild;
    function draw(html) { panel.innerHTML = html; var b = panel.querySelector('button'); if (b) b.focus(); }
    function close() { if (back.parentNode) back.parentNode.removeChild(back); doc.removeEventListener('keydown', onKey, true); }
    function onKey(e) { if (e.key === 'Escape' && !busy) close(); }
    var busy = false;
    function setButtons(off) {
      Array.prototype.forEach.call(panel.querySelectorAll('button'), function (b) { b.disabled = off; });
    }
    function answer(agree) {
      if (busy) return;
      busy = true;
      setButtons(true);
      var old = panel.querySelector('.jeo__err');
      if (old) old.parentNode.removeChild(old);
      Promise.resolve(opts.send(consentBody(opts.offer, opts.attemptId, agree))).then(function () {
        busy = false; close(); opts.done();
      }, function (e) {
        busy = false;
        setButtons(false);
        // one error line at a time, however many times the learner retries
        var p = doc.createElement('p'); p.className = 'jeo__err'; p.setAttribute('role', 'alert');
        p.textContent = (e && e.message) || 'Chưa lưu được, thử lại nhé.';
        panel.appendChild(p);
      });
    }
    back.addEventListener('click', function (e) {
      if (e.target === back) { if (!busy) close(); return; }
      var b = e.target.closest && e.target.closest('[data-jeo]');
      if (!b) return;
      var k = b.getAttribute('data-jeo');
      if (busy) return;
      if (k === 'agree') answer(true);
      else if (k === 'decline') draw(stepTwo(opts.offer));
      else if (k === 'commit') answer(false);
      else if (k === 'back') draw(stepOne(opts.offer));
    });
    doc.addEventListener('keydown', onKey, true);
    doc.body.appendChild(back);
    draw(stepOne(opts.offer));
    return { close: close };
  }

  return { offerOf: offerOf, weakLine: weakLine, suggestLines: suggestLines, commitLines: commitLines,
    consentBody: consentBody, stepOne: stepOne, stepTwo: stepTwo, show: show };
});
