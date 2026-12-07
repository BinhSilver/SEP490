(function () {
  'use strict';

  // Keep underlined targets, existing ruby, markup and entities out of the reading requests.
  var protectedParts = /(<u\b(?:"[^"]*"|'[^']*'|[^'">])*>[\s\S]*?<\/u\s*>|<ruby\b[^>]*>[\s\S]*?<\/ruby\s*>|<!--[\s\S]*?-->|<(?:"[^"]*"|'[^']*'|[^'">])*>|&(?:#\d+|#x[\da-f]+|[a-z][\w]*);)/gi;
  var rubyMarkup = /<(?:rt|rp)\b[^>]*>[\s\S]*?<\/(?:rt|rp)\s*>|<\/?ruby\b[^>]*>/gi;

  function parts(value) {
    return String(value || '').split(protectedParts).filter(Boolean);
  }

  function canAnnotate(text) {
    return !/^[<&]/.test(text) && /\p{Script=Han}/u.test(text);
  }

  function create(fetchReadings) {
    var cache = new Map();
    var pending = new Map();

    function html(value) {
      return parts(value).map(function (part) {
        if (/^<u\b/i.test(part) || (/^<ruby\b/i.test(part) && /<u\b/i.test(part))) {
          return part.replace(rubyMarkup, '');
        }
        return canAnnotate(part) ? cache.get(part) || part : part;
      }).join('');
    }

    function load(values) {
      var texts = Array.from(new Set(values.flatMap(parts).filter(canAnnotate)))
        .filter(function (text) { return !cache.has(text); });
      if (!texts.length) return null;
      var missing = texts.filter(function (text) { return !pending.has(text); });
      for (var index = 0; index < missing.length; index += 200) {
        var batch = missing.slice(index, index + 200);
        requestBatch(batch);
      }
      return Promise.all(texts.map(function (text) { return pending.get(text); }));
    }

    function requestBatch(batch) {
      var request = fetchReadings(batch).then(function (data) {
        batch.forEach(function (text, index) { cache.set(text, data.html[index] || text); });
      }).finally(function () {
        batch.forEach(function (text) { pending.delete(text); });
      });
      batch.forEach(function (text) { pending.set(text, request); });
    }

    return { html: html, load: load };
  }

  window.JlptFurigana = { create: create };
})();
