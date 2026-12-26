/* Dependency-free tests of the exact JavaScript embedded in api_tail.html.
 * These are logic tests, not browser DOM/integration tests. */
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const src=fs.readFileSync(path.join(__dirname,'../src/main/resources/api_tail.html'),'utf8');
const range=(start,end)=>src.slice(src.indexOf(start),src.indexOf(end));
const code=[
  "const FORM='application/x-www-form-urlencoded', JSON_TYPE='application/json', MULTIPART='multipart/form-data';",
  "const MAX_RESPONSE=16*1024*1024; const location=new URL('http://127.0.0.1:18781/api');",
  range('  function prettyJson','  function parameter'),
  range('  function appendParameterPairs','  function makeView'),
  range('  function buildURL','  function showError'),
  range('  async function readResponse','  function formatBytes'),
  'return {prettyJson,checkValue,buildURL,parseHeaders,buildRequest,toCurl,readResponse};'
].join('\n');
const f=new Function(code)();
const row=(name,kind,value,enabled=true)=>({p:{name,kind,type:kind},enabled:{checked:enabled},value:{value}});
const base={e:{method:'GET',response:'application/json'},route:{value:'/v1/person/{name}'},pathRows:[row('name','text','Fred + Roos')],getRows:[row('count','long','9223372036854775807')],query:{value:'q=a%26b'},headers:{value:'X-Trace: a:b:c'},auth:{value:'none'},timeout:{value:'60'}};
(async()=>{
  assert.equal(f.buildURL(base).href,'http://127.0.0.1:18781/v1/person/Fred%20%2B%20Roos?count=9223372036854775807&q=a%26b');
  assert.throws(()=>f.buildURL({...base,route:{value:'//example.com/'}}),/root-relative/);
  assert.throws(()=>f.buildURL({...base,pathRows:[row('name','text','../admin')]}),/single path segment/);
  assert.throws(()=>f.checkValue({name:'age',kind:'integer',type:'Integer'},'2147483648'),/outside/);
  assert.throws(()=>f.checkValue({name:'age',kind:'long',type:'Long'},'9223372036854775808'),/outside/);
  assert.throws(()=>f.checkValue({name:'f',kind:'float',type:'Float'},'1e40'),/finite/);
  const original='{"id":9223372036854775807,"id":2,"s":"a \\"quoted\\" { }","a":[1e+15,{}]}';
  const formatted=f.prettyJson(original);
  assert(formatted.includes('9223372036854775807')&&formatted.includes('1e+15')&&formatted.match(/"id"/g).length===2);
  assert.deepEqual(JSON.parse(formatted),JSON.parse(original));
  assert.throws(()=>f.prettyJson('{bad'));
  assert.equal(f.parseHeaders('X-Test: a:b:c').get('x-test'),'a:b:c');
  assert.throws(()=>f.parseHeaders('Cookie: abc'),/cannot be set/);
  assert.throws(()=>f.parseHeaders('X-Test: a\nx-test: b'),/Duplicate/);
  const post={...base,e:{method:'POST',response:'text/plain'},route:{value:'/form'},pathRows:[],getRows:[],query:{value:''},mode:{value:'application/x-www-form-urlencoded'},formRows:[row('text','text',"a'b&="),row('empty','text','')],formExtra:{value:'q=%2B'}};
  const form=f.buildRequest(post);
  assert.equal(form.body,'text=a%27b%26%3D&empty=&q=%2B');
  assert.match(f.toCurl(form),/--data-raw/);
  const auth={...base,auth:{value:'basic'},username:{value:'fred'},password:{value:'secret'}};
  assert.equal(f.buildRequest(auth).headers.get('authorization'),'Basic '+btoa('fred:secret'));
  assert(!f.toCurl(f.buildRequest(auth,true)).includes('secret'));
  const r=await f.readResponse(new Response(Uint8Array.from([0,255,1])));
  assert.deepEqual([...r.bytes],[0,255,1]);assert.equal(r.truncated,false);
  const large=await f.readResponse(new Response(new Uint8Array(16*1024*1024+1)));
  assert.equal(large.bytes.length,16*1024*1024);assert.equal(large.truncated,true);
  console.log('JS LOGIC PASS: URL encoding, type ranges, lossless JSON formatting, header validation, cURL, auth and response buffering.');
})().catch(err=>{console.error(err);process.exitCode=1;});
