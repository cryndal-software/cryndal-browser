package com.cryndal.browser;

import android.webkit.WebView;

/**
 * পাসওয়ার্ড ধরা আর বসানোর ছোট স্ক্রিপ্ট।
 *
 * সেভ: লগইন বোতাম চাপা, ফর্ম সাবমিট, Enter, পেজ ছাড়ার আগে — যেকোনো একটায়
 * ফর্মের ইউজারনেম আর পাসওয়ার্ড নিয়ে BBCreds.offer(...) ডাকা হয়। প্রম্পট
 * আসল ঠিকানা থেকে নিজে হোস্ট ঠিক করে, পেজ যা পাঠায় তা নয়।
 *
 * বসানো: ব্যবহারকারী নিজে চাপলে তখনই চলে, পেজ নিজে ডাকতে পারে না।
 */
final class Autofill {

    private Autofill() { }

    /**
     * সেভ শোনার স্ক্রিপ্ট। প্রতি পেজে নতুন করে বসে, কিছু জমা রাখে না।
     * username আর password আলাদা ফর্মে বা ফর্মের বাইরে থাকলেও ধরা পড়ে।
     */
    static String saveScript() {
        return "(function(){"
                + "if(window.__bbCredInit)return;window.__bbCredInit=true;"
                + "var last='';"
                + "function hint(el){try{return ((el.getAttribute('autocomplete')||'')+' '"
                + "+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '"
                + "+(el.getAttribute('aria-label')||'')+' '+(el.type||'')).toLowerCase();}"
                + "catch(e){return '';}}"
                + "function seen(el){try{return el.getClientRects().length>0;}catch(e){return false;}}"
                + "function usable(el,v){"
                + "if(!el||el.disabled||el.readOnly)return false;"
                + "if(((el.type||'text')+'').toLowerCase()==='hidden')return false;"
                + "if(v){var s=el.value||'';if(!s||s.length>200)return false;}"
                + "return seen(el);}"
                + "function pwField(v){"
                + "var all=document.querySelectorAll('input[type=password]');"
                + "var cur=null,first=null,fb=null;"
                + "for(var i=0;i<all.length;i++){var el=all[i];"
                + "if(!usable(el,v))continue;"
                + "var h=hint(el);"
                + "if(/confirm|repeat|retype|verify/.test(h))continue;"
                + "if(!fb)fb=el;"
                + "if(/current|old/.test(h)){cur=el;break;}"
                + "if(!first)first=el;}"
                + "return cur||first||fb;}"
                + "function userField(pw,v){"
                + "var all=document.querySelectorAll('input');"
                + "var idx=-1,i,el,ty,h;"
                + "for(i=0;i<all.length;i++)if(all[i]===pw){idx=i;break;}"
                + "var bh=null,before=null,ah=null,after=null;"
                + "for(i=0;i<all.length;i++){"
                + "el=all[i];if(el===pw)continue;"
                + "ty=(el.getAttribute('type')||'text').toLowerCase();"
                + "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;"
                + "if(!usable(el,v))continue;"
                + "h=hint(el);"
                + "if(/search|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;"
                + "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);"
                + "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}"
                + "return bh||before||ah||after||null;}"
                + "function report(){"
                + "var pw=pwField(true);if(!pw)return;"
                + "var uf=userField(pw,true);"
                + "var u=uf?((uf.value||'').trim()):'';"
                + "var p=pw.value||'';"
                + "if(!p||p.length>200)return;"
                + "var k=u+'\\u0001'+p;if(k===last)return;last=k;"
                + "try{if(window.BBCreds)window.BBCreds.offer(u,p);}catch(e){}}"
                + "document.addEventListener('submit',function(){report();setTimeout(report,120);},true);"
                + "document.addEventListener('keydown',function(e){"
                + "if(e.keyCode===13||e.key==='Enter'){report();setTimeout(report,450);}},true);"
                + "document.addEventListener('click',function(e){"
                + "var t=e.target,form=false,s='',n=0;"
                + "while(t&&t!==document&&n<3){"
                + "if(t.tagName==='FORM')form=true;"
                + "try{s+=' '+(t.innerText||'').slice(0,120)+' '"
                + "+(t.getAttribute('aria-label')||'')+' '+(t.getAttribute('type')||'')+' '"
                + "+(t.id||'')+' '+(typeof t.className==='string'?t.className:'');}catch(e2){}"
                + "t=t.parentNode;n++;}"
                + "s=s.toLowerCase();"
                + "if(!form&&!/log.?in|sign.?in|sign.?up|continue|next|submit|enter|লগইন/.test(s))return;"
                + "setTimeout(report,900);},true);"
                + "window.addEventListener('pagehide',report,true);"
                + "window.addEventListener('beforeunload',report,true);"
                + "document.addEventListener('visibilitychange',function(){"
                + "if(document.visibilityState==='hidden')report();},true);"
                + "})();";
    }

    /**
     * পাসওয়ার্ড (আর পাশের ইউজারনেম) বসায়।
     * ফেরে: 'ok' = পাসওয়ার্ড বসেছে, 'user' = শুধু ইউজারনেম, 'none' = কিছু না।
     */
    static String fillScript(String user, String pass) {
        String u = org.json.JSONObject.quote(user == null ? "" : user);
        String p = org.json.JSONObject.quote(pass == null ? "" : pass);
        return "(function(u,p){"
                + "function set(el,v){"
                + "if(!el)return;"
                + "try{var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');"
                + "if(d&&d.set)d.set.call(el,v);else el.value=v;}catch(e){el.value=v;}"
                + "try{el.dispatchEvent(new Event('input',{bubbles:true}));"
                + "el.dispatchEvent(new Event('change',{bubbles:true}));}"
                + "catch(e){try{var ev=document.createEvent('HTMLEvents');"
                + "ev.initEvent('input',true,true);el.dispatchEvent(ev);"
                + "ev=document.createEvent('HTMLEvents');ev.initEvent('change',true,true);"
                + "el.dispatchEvent(ev);}catch(e2){}}}"
                + "function hint(el){try{return ((el.getAttribute('autocomplete')||'')+' '"
                + "+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '"
                + "+(el.getAttribute('aria-label')||'')+' '+(el.type||'')).toLowerCase();}"
                + "catch(e){return '';}}"
                + "function seen(el){try{return el.getClientRects().length>0;}catch(e){return false;}}"
                + "function usable(el){"
                + "if(!el||el.disabled||el.readOnly)return false;"
                + "if(((el.type||'text')+'').toLowerCase()==='hidden')return false;"
                + "return seen(el);}"
                + "function pwField(){"
                + "var all=document.querySelectorAll('input[type=password]');"
                + "var cur=null,first=null,fb=null;"
                + "for(var i=0;i<all.length;i++){var el=all[i];"
                + "if(!usable(el))continue;"
                + "var h=hint(el);"
                + "if(/confirm|repeat|retype|verify/.test(h))continue;"
                + "if(!fb)fb=el;"
                + "if(/current|old/.test(h)){cur=el;break;}"
                + "if(!first)first=el;}"
                + "return cur||first||fb;}"
                + "function userField(pw){"
                + "var all=document.querySelectorAll('input');"
                + "var idx=-1,i,el,ty,h;"
                + "for(i=0;i<all.length;i++)if(all[i]===pw){idx=i;break;}"
                + "var bh=null,before=null,ah=null,after=null;"
                + "for(i=0;i<all.length;i++){"
                + "el=all[i];if(el===pw)continue;"
                + "ty=(el.getAttribute('type')||'text').toLowerCase();"
                + "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;"
                + "if(!usable(el))continue;"
                + "h=hint(el);"
                + "if(/search|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;"
                + "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);"
                + "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}"
                + "return bh||before||ah||after||null;}"
                + "var pw=pwField();"
                + "if(pw){"
                + "var un=userField(pw);"
                + "if(un)set(un,u);"
                + "set(pw,p);"
                + "try{pw.focus();}catch(e){}"
                + "return 'ok';}"
                + "var only=userField(null);"
                + "if(only){set(only,u);return 'user';}"
                + "return 'none';"
                + "})(" + u + "," + p + ");";
    }

    /**
     * লগইন ফর্ম আছে কি না দেখার স্ক্রিপ্ট।
     * দৃশ্যমান পাসওয়ার্ড ঘর পেলেই একবার BBCreds.login() ডাকে, তাই সেভ করা
     * পাসওয়ার্ডের বার শুধু লগইন পেজেই আসে — সাইটের অন্য পেজে নয়।
     */
    static String detectScript() {
        return "(function(){"
                + "if(window.__bbCredLogin)return;window.__bbCredLogin=true;"
                + "var sent=false,obs=null;"
                + "function has(){"
                + "var all=document.querySelectorAll('input[type=password]');"
                + "for(var i=0;i<all.length;i++){var el=all[i];"
                + "if(el.disabled)continue;"
                + "var r=null;try{r=el.getClientRects();}catch(e){}"
                + "if(r&&r.length>0)return true;}"
                + "return false;}"
                + "function check(){"
                + "if(sent||!has())return;"
                + "sent=true;"
                + "if(obs){try{obs.disconnect();}catch(e){}obs=null;}"
                + "try{if(window.BBCreds&&window.BBCreds.login)window.BBCreds.login();}catch(e){}}"
                + "function start(){"
                + "check();"
                + "if(sent)return;"
                + "try{obs=new MutationObserver(check);"
                + "obs.observe(document.documentElement,{childList:true,subtree:true});}catch(e){obs=null;}"
                + "setTimeout(function(){if(obs){try{obs.disconnect();}catch(e){}obs=null;}},10000);}"
                + "setTimeout(start,250);"
                + "document.addEventListener('focusin',check,true);"
                + "document.addEventListener('click',check,true);"
                + "})();";
    }

    /** পেজে এখনই দৃশ্যমান পাসওয়ার্ড ঘর আছে কি না: '1' বা '0' ফেরে */
    static String loginQuery() {
        return "(function(){"
                + "var all=document.querySelectorAll('input[type=password]');"
                + "for(var i=0;i<all.length;i++){var el=all[i];"
                + "if(el.disabled)continue;"
                + "var r=null;try{r=el.getClientRects();}catch(e){}"
                + "if(r&&r.length>0)return '1';}"
                + "return '0';})()";
    }

    /** সেভ-শোনা স্ক্রিপ্ট পেজে বসায়; http/https ছাড়া কিছুই হয় না */
    static void injectSave(WebView web) {
        if (web == null) return;
        try {
            web.evaluateJavascript(saveScript(), null);
            web.evaluateJavascript(detectScript(), null);
        } catch (Exception ignored) { }
    }
}
