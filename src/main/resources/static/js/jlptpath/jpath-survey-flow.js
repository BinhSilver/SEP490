/* [JLAS-W0108] jpath-survey-flow.js — survey step order and the hand-offs of the JLPT path (pure rules, no DOM).
 *
 * window.JpathSurveyFlow:
 *   visibleSteps(answers, jpathOn)        step keys in order; answers = {goal, studied}
 *   defaultKanaChoice(months)             'REVIEW' below 3 months of study, else null
 *   selfReportedLevelFor(studied)         'UNKNOWN' when studied ('YES'), else 'FROM_ZERO'
 *   buildPreferenceBody(answers)          PUT /api/learning/jlpt/entry-preferences body, or {error:'kana'|'days'}
 *   targetDisabled(level, config)         target level not released yet (only when the path is on)
 *   smartTestHandoffUrl(config, goal, id) confirmation page after Smart Test, or null (legacy flow)
 *   afterSurveyUrl(config, survey, pathStatus, context) where "Xem lộ trình" goes, or null (Smart Test invitation /
 *                                         legacy flow); context = {edit, smartTestStatus}
 *   keepsPath(pathStatus)                 the learner already has an ACTIVE or PAUSED path
 *   editStartStep(edit, answers)          first step for /survey?edit=1|goal|days, or null
 * A missing config or enabled=false always means the legacy behaviour.
 */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathSurveyFlow = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function () {
  'use strict';

  var KANA_REVIEW_BELOW_MONTHS = 3;

  function isOn(config) {
    return Boolean(config && config.enabled);
  }

  // [JLAS-W0108] Owner 07/11: a communication goal is asked once here; its own survey asks the rest.
  var COMM_GOALS = ['BA', 'TRAVEL', 'DAILY_LIFE'];

  function visibleSteps(answers, jpathOn, commOn) {
    var a = answers || {};
    if (jpathOn && commOn && COMM_GOALS.indexOf(a.goal) >= 0) return ['goal'];
    var studied = a.studied === 'YES';
    var steps;
    if (!jpathOn) {
      steps = ['studied'];
      if (studied) steps.push('duration', 'level');
      steps.push('goal');
      if (a.goal === 'JLPT') steps.push('target');
      steps.push('minutes');
      return steps;
    }
    steps = ['goal', 'studied'];
    // Before the goal is chosen the JLPT order is counted, the goal most learners pick.
    if (!a.goal || a.goal === 'JLPT') {
      // While "studied" is unanswered the longer branch is counted, so the first screen reads 1/8.
      // F21 (team 10/11): a learner who studied says their level, so Smart Test starts there instead of at N5
      if (studied || !a.studied) {
        steps.push('duration', 'level');
        // owner 01/12: only a beginner or N5 is asked about the kana; N4 and up already read it
        if (asksKana(a.level)) steps.push('kana');
      }
      steps.push('target');
      // owner 01/12: a target at or below the level the learner says they have → "how is that level now?"
      if (isReview(a.level, a.target)) {
        steps.push('review');
        if (a.review === 'SOLID' && !a.addingPath) { steps.push('commOffer'); return steps; }
      }
      steps.push('minutes', 'days');
      return steps;
    }
    if (studied) steps.push('duration', 'level');
    steps.push('minutes');
    return steps;
  }

  var RANK = { N5: 1, N4: 2, N3: 3, N2: 4, N1: 5 };

  function asksKana(level) { return !level || level === 'UNKNOWN' || level === 'N5'; }

  /** The learner says they are at `level` and aims at `target` at or below it: a review, not a new level. */
  function isReview(level, target) {
    return !!(RANK[level] && RANK[target] && RANK[target] <= RANK[level]);
  }

  /** Owner 01/12: duration step → the level marked "Gợi ý" on the level step (months as in the duration radios). */
  function suggestedLevel(months) {
    var m = Number(months);
    if (!months || !isFinite(m)) return null;
    if (m < 3) return 'UNKNOWN';
    if (m < 6) return 'N5';
    if (m < 12) return 'N4';
    return 'N3';
  }

  function defaultKanaChoice(months) {
    if (months === null || months === undefined || months === '') return null;
    var value = Number(months);
    return isFinite(value) && value < KANA_REVIEW_BELOW_MONTHS ? 'REVIEW' : null;
  }

  function selfReportedLevelFor(studied, level) {
    if (studied !== 'YES') return 'FROM_ZERO';
    return ['N5', 'N4', 'N3', 'N2', 'N1'].indexOf(level) >= 0 ? level : 'UNKNOWN';
  }

  function buildPreferenceBody(answers) {
    var a = answers || {};
    var studied = a.studied === 'YES';
    var skillDays = Array.isArray(a.skillDays) ? a.skillDays.slice() : [];
    var restDays = Array.isArray(a.restDays) ? a.restDays.slice() : [];
    if (studied && a.kanaChoice !== 'REMEMBER' && a.kanaChoice !== 'REVIEW') return { error: 'kana' };
    if (skillDays.length !== 2) return { error: 'days' };
    return {
      studiedBefore: studied,
      kanaChoice: studied ? a.kanaChoice : 'NONE',
      skillDays: skillDays,
      restDays: restDays
    };
  }

  function targetDisabled(level, config) {
    if (!isOn(config)) return false;
    var released = Array.isArray(config.releasedLevels) ? config.releasedLevels : [];
    return released.indexOf(level) < 0;
  }

  function smartTestHandoffUrl(config, goal, attemptId) {
    if (!isOn(config) || goal !== 'JLPT' || attemptId === null || attemptId === undefined || attemptId === '') return null;
    return '/learning/jlpt/confirm?source=SMART_TEST&assessmentAttemptId=' + encodeURIComponent(attemptId);
  }

  function keepsPath(pathStatus) {
    return pathStatus === 'ACTIVE' || pathStatus === 'PAUSED';
  }

  function afterSurveyUrl(config, survey, pathStatus, context) {
    if (!isOn(config) || !survey || survey.goal !== 'JLPT') return null;
    // Preflight C8: a learner whose path is ACTIVE/PAUSED does not retake Smart Test.
    if (keepsPath(pathStatus)) return '/learning/jlpt/start';
    if (survey.selfReportedLevel === 'FROM_ZERO') return '/learning/jlpt/start';
    // owner 07/11: studied but does not remember kana -> no Smart Test (it cannot be read), start at N5 with kana review
    if (context && context.kanaChoice === 'REVIEW') return '/learning/jlpt/start';
    // ?edit=days came from the start route (no entry answers yet): an existing Smart Test attempt goes back there
    // (→ confirm) instead of starting a new attempt. ?edit=1 after a restart still offers a fresh Smart Test.
    var c = context || {};
    if (c.edit === 'days' && (c.smartTestStatus === 'IN_PROGRESS' || c.smartTestStatus === 'SUBMITTED')) {
      return '/learning/jlpt/start';
    }
    return null;
  }

  function editStartStep(edit, answers) {
    if (edit === '1' || edit === 'goal') return 'goal';
    if (edit !== 'days') return null;
    var a = answers || {};
    // Preflight C7: a learner who studied but has no kana choice answers kana before the days.
    if (a.studied === 'YES' && a.kanaChoice !== 'REMEMBER' && a.kanaChoice !== 'REVIEW') return 'kana';
    return 'days';
  }

  return {
    visibleSteps: visibleSteps, asksKana: asksKana, isReview: isReview, suggestedLevel: suggestedLevel,
    defaultKanaChoice: defaultKanaChoice,
    selfReportedLevelFor: selfReportedLevelFor,
    buildPreferenceBody: buildPreferenceBody,
    targetDisabled: targetDisabled,
    smartTestHandoffUrl: smartTestHandoffUrl,
    afterSurveyUrl: afterSurveyUrl,
    keepsPath: keepsPath,
    editStartStep: editStartStep
  };
});
