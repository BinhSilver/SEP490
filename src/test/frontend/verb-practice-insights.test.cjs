const test=require('node:test');const assert=require('node:assert/strict');const fs=require('node:fs');const path=require('node:path');const vm=require('node:vm');
const sandbox={window:{}};
vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/verb-practice-insights.js'),'utf8'),sandbox);
const {filterVerbs,summarize,reviewCount}=sandbox.window.VerbPracticeInsights;
const pool=[{level:'N5',group:1,form:'TE',count:2},{level:'N4',group:2,form:'NAI',count:3},{level:'N1',group:3,form:'TE',count:1}];
test('review availability uses selected forms, levels and group together',()=>{
 assert.equal(reviewCount(pool,{level:'ALL',group:0,forms:['NAKATTA']}),0);
 assert.equal(reviewCount(pool,{level:'ALL',group:0,forms:[]}),0);
 assert.equal(reviewCount(pool,{level:'N5',group:2,forms:['TE']}),0);
 assert.equal(reviewCount(pool,{level:'N4',group:0,forms:['TE']}),0);
 assert.equal(reviewCount(pool,{level:'N1,N5',group:0,forms:['TE']}),3);
 assert.equal(reviewCount(pool,{level:'ALL',group:2,forms:['NAI','TE']}),3);
 assert.equal(reviewCount(pool,{level:'ALL',group:0,forms:['NAI','TE']}),6);
 assert.equal(reviewCount(undefined,{level:'ALL',group:0,forms:['TE']}),0);
});
const verbs=[{word:'書く',reading:'かく',meaning:'viết',group:1,level:'N5'},{word:'食べる',reading:'たべる',meaning:'ăn',group:2,level:'N5'},{word:'調べる',reading:'しらべる',meaning:'tra cứu',group:2,level:'N4'},{word:'勉強する',reading:'べんきょうする',meaning:'học',group:3,level:'N4'}];
test('verb group and JLPT level filters intersect',()=>{
 assert.equal(filterVerbs(verbs,2,'N4','').length,1);assert.equal(filterVerbs(verbs,2,'N4','')[0].word,'調べる');
 assert.equal(filterVerbs(verbs,0,'ALL','').length,4);assert.equal(filterVerbs(verbs,1,'N4','').length,0);
});
test('catalog searches Japanese, readings and Vietnamese meanings',()=>{
 for(const query of ['調べる','しらべ','tra cứu'])assert.equal(filterVerbs(verbs,0,'ALL',query)[0].word,'調べる');
 assert.equal(filterVerbs(verbs,2,'N4','ăn').length,0);
});
const forms=[{id:'TE',label:'Thể て'},{id:'NAI',label:'Thể ない'}];
test('result summary measures streaks, skips and form-level accuracy',()=>{
 const result=summarize([{form:'Thể て',correct:true},{form:'Thể て',correct:true},{form:'Thể ない',correct:false,supplied:'(Bỏ qua)'},{form:'Thể ない',correct:true},{form:'Thể て',correct:false}],forms);
 assert.equal(result.bestChain,2);assert.equal(result.skipped,1);assert.equal(result.weak.id,'NAI');
 assert.equal(result.sections[0].total,3);assert.equal(result.sections[0].correct,2);assert.equal(result.sections[0].percent,67);
});
test('empty and perfect rounds do not invent a weak form',()=>{
 const empty=summarize([],forms);assert.equal(empty.bestChain,0);assert.equal(empty.weak,null);assert.equal(empty.sections.length,0);
 const perfect=summarize([{form:'Thể て',correct:true},{form:'Thể ない',correct:true}],forms);assert.equal(perfect.bestChain,2);assert.equal(perfect.weak,null);
});
test('unknown form labels can be reviewed without sending a fabricated form id',()=>{
 const result=summarize([{form:'Unknown',correct:false}],forms);assert.equal(result.sections.length,1);assert.equal(result.sections[0].id,null);assert.equal(result.weak,null);
});
