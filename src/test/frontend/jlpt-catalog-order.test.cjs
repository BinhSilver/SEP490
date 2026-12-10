const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const order=require('../../main/resources/static/js/pages/jlpt-catalog-order.js');

test('dated source papers keep their JLPT classification and receive numbered titles too',()=>{
  const metadata={N5_MOCK_005:{kind:'JLPT',year:2013,month:7,practiceNumber:4},N5_MOCK_006:{kind:'JLPT',year:2018,month:null,practiceNumber:3}};
  assert.equal(order.kind({code:'N5_MOCK_005'},metadata),'JLPT');
  assert.equal(order.kind({code:'N5_MOCK_005',title:'Đề Luyện Tập Số 4'}),'JLPT');
  assert.equal(order.title({code:'N5_MOCK_005'},metadata),'Đề Luyện Tập Số 4');
  assert.equal(order.title({code:'N5_MOCK_006',month:12},metadata),'Đề Luyện Tập Số 3');
  assert.equal(order.title({code:'N3_2024_07',title:'Đề Luyện Tập Số 1'}),'Đề Luyện Tập Số 1');
});
test('simulations use numbered practice titles while old Mock exams stay separate',()=>{
  assert.equal(order.title({code:'N3_MOCK_001'}),'Đề Luyện Tập Số 1');
  assert.equal(order.title({code:'N3_MOCK_003'}),'Đề Luyện Tập Số 3');
  assert.equal(order.kind({code:'N4_MOCK_2'}),'MOCK');
  assert.equal(order.title({code:'N4_MOCK_2',title:'N4 Mock test 2'}),'N4 Mock test 2');
});
test('sorts JLPT before simulations, prioritizes verified complete exams within each kind',()=>{
  const exams=[{code:'N3_MOCK_003'},{code:'N3_2025_12',year:2025,month:12},{code:'N3_MOCK_001'},{code:'N3_2024_07',year:2024,month:7},{code:'N3_MOCK_002'}];
  const metadata={N3_2024_07:{resourceComplete:true},N3_MOCK_002:{resourceComplete:true}};
  const sorted=order.sort(exams,metadata);
  assert.deepEqual(sorted.map(e=>e.code),['N3_2024_07','N3_2025_12','N3_MOCK_002','N3_MOCK_001','N3_MOCK_003']);
  assert.equal(exams[0].code,'N3_MOCK_003','does not mutate caller data');
});
test('ties use recent periods and ascending practice numbers; unknown readiness is not complete',()=>{
  const exams=[{code:'N3_2023_12',year:2023,month:12},{code:'N3_2024_07',year:2024,month:7},{code:'N3_2024_12',year:2024,month:12}];
  assert.deepEqual(order.sort(exams,{}).map(e=>e.code),['N3_2024_12','N3_2024_07','N3_2023_12']);
  assert.deepEqual(order.sort([3,1,2].map(n=>({code:'N3_MOCK_00'+n})),{}).map(e=>e.code),['N3_MOCK_001','N3_MOCK_002','N3_MOCK_003']);
});

const source=fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-library.js'),'utf8');
const flush=()=>new Promise(resolve=>setImmediate(resolve));
function page(exams,metadata,failMetadata=false){
  const nodes=new Map();function node(id){if(!nodes.has(id))nodes.set(id,{innerHTML:'',textContent:'',hidden:false,listeners:{},addEventListener(k,v){this.listeners[k]=v;}});return nodes.get(id);}
  const requests=[];
  const context={document:{getElementById:node,querySelector(){return node('levels');}},window:{JlptCatalogOrder:order,scrollTo(){}},fetch:async url=>{
    requests.push(url);
    return url.startsWith('/JLPT/')?{ok:!failMetadata,json:async()=>({exams:metadata})}:{ok:true,json:async()=>({success:true,data:exams})};
  }};
  vm.runInNewContext(source,context);return{node,requests};
}
test('the page sorts the entire result before pagination and renders numbered names',async()=>{
  const exams=[{code:'N3_MOCK_003',level:'N3',questionCount:100,durationMinutes:120},...Array.from({length:12},(_,n)=>({code:'N3_'+(2010+n)+'_07',level:'N3',year:2010+n,month:7,questionCount:100,durationMinutes:120}))];
  const metadata={N3_2010_07:{resourceComplete:true}};
  order.sort(exams,metadata).forEach((e,i)=>{metadata[e.code]={...metadata[e.code],practiceNumber:i+1};});
  const p=page(exams,metadata);await flush();
  const first=p.node('jlptExamGrid').innerHTML;
  assert.ok(first.indexOf('N3_2010_07')<first.indexOf('N3_2021_07'));
  assert.doesNotMatch(first,/N3_MOCK_003/);
  assert.match(first,/<h3>Đề Luyện Tập Số 1<\/h3>/);
  p.node('jlptPagination').listeners.click({target:{closest(){return{dataset:{page:'2'}};}}});
  assert.match(p.node('jlptExamGrid').innerHTML,/Đề Luyện Tập Số 11/);
  assert.match(p.node('jlptExamGrid').innerHTML,/Đề Luyện Tập Số 13/);
  assert.equal(p.requests.filter(x=>x.startsWith('/JLPT/')).length,1);
});
test('metadata failure keeps the catalog usable and retains premium locks',async()=>{
  const p=page([{code:'N3_MOCK_001',level:'N3',locked:true,questionCount:100,durationMinutes:120}],{},true);await flush();
  assert.match(p.node('jlptExamGrid').innerHTML,/Đề Luyện Tập Số 1/);
  assert.match(p.node('jlptExamGrid').innerHTML,/href="\/premium"/);
  assert.doesNotMatch(p.node('jlptExamGrid').innerHTML,/data-exam-code=/);
});
test('the packaged audit metadata classifies source N5 papers and prioritizes the complete N4 paper',()=>{
  const metadata=JSON.parse(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/JLPT/catalog-presentation.json'),'utf8')).exams;
  for(const code of ['N5_MOCK_005','N5_MOCK_006','N5_MOCK_007','N5_MOCK_008'])assert.equal(metadata[code].kind,'JLPT');
  assert.equal(order.title({code:'N5_MOCK_006'},metadata),'Đề Luyện Tập Số 3');
  const rows=[{code:'N4_2025_12',year:2025,month:12},{code:'N4_MOCK_001'},{code:'N4_2024_07',year:2024,month:7}];
  assert.deepEqual(order.sort(rows,metadata).map(e=>e.code),['N4_2024_07','N4_2025_12','N4_MOCK_001']);
});
