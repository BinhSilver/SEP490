(function(root,factory){
  'use strict';var api=factory();
  if(typeof module==='object'&&module.exports)module.exports=api;
  else root.JlptCatalogOrder=api;
})(typeof window!=='undefined'?window:this,function(){
  'use strict';
  // These source papers retain legacy MOCK codes; their names no longer carry the dates.
  var sourcePapers={N5_MOCK_005:{kind:'JLPT',year:2013,month:7},N5_MOCK_006:{kind:'JLPT',year:2018,month:null},N5_MOCK_007:{kind:'JLPT',year:2021,month:12},N5_MOCK_008:{kind:'JLPT',year:2024,month:7}};
  function entry(exam,metadata){return metadata&&metadata[exam.code]||sourcePapers[exam.code]||{};}
  function kind(exam,metadata){
    var known=entry(exam,metadata).kind;
    if(['JLPT','MOCK','SIMULATION'].includes(known))return known;
    if(/^N[1-5]_\d{4}(?:_(?:07|12))?$/.test(exam.code||'')||/Bộ tài liệu\s+\d{4}/i.test(exam.title||''))return 'JLPT';
    if(/^N[1-5]_MOCK_\d{3,}$/.test(exam.code||''))return 'SIMULATION';
    return 'MOCK';
  }
  function number(exam){var match=String(exam.code||'').match(/_MOCK_(\d+)$/);return match?Number(match[1]):0;}
  function period(exam,metadata){
    var known=entry(exam,metadata),year=known.year!=null?known.year:exam.year,month=known.month!=null?known.month:exam.month;
    // Source metadata can explicitly state that the month is unknown.
    if(Object.prototype.hasOwnProperty.call(known,'month'))month=known.month;
    return {year:Number(year)||0,month:Number(month)||0};
  }
  function title(exam,metadata){
    var assigned=Number(entry(exam,metadata).practiceNumber);
    if(Number.isInteger(assigned)&&assigned>0)return 'Đề Luyện Tập Số '+assigned;
    if(/^Đề Luyện Tập Số [1-9]\d*$/.test(exam.title||''))return exam.title;
    if(kind(exam,metadata)==='SIMULATION')return 'Đề Luyện Tập Số '+number(exam);
    return exam.title||'Đề Luyện Tập';
  }
  function compare(a,b,metadata){
    var rank={JLPT:0,MOCK:1,SIMULATION:2},aKind=kind(a,metadata),bKind=kind(b,metadata);
    var group=rank[aKind]-rank[bKind];if(group)return group;
    var complete=Number(entry(b,metadata).resourceComplete===true)-Number(entry(a,metadata).resourceComplete===true);if(complete)return complete;
    if(aKind==='SIMULATION'){var order=number(a)-number(b);if(order)return order;}
    var aDate=period(a,metadata),bDate=period(b,metadata);
    return bDate.year-aDate.year||bDate.month-aDate.month||String(a.code).localeCompare(String(b.code),'vi',{numeric:true});
  }
  function sort(exams,metadata){return exams.slice().sort(function(a,b){return compare(a,b,metadata);});}
  return {kind:kind,title:title,sort:sort};
});
