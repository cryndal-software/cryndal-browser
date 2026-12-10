/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.webkit.WebView
import org.json.JSONObject

object Autofill {

    fun saveScript(): String = "(function(){" +
        "if(window.__bbCredInit)return;window.__bbCredInit=true;" +
        "var last='',cachedU='',cachedP='';" +
        "function hint(el){try{return ((el.getAttribute('autocomplete')||'')+' '" +
        "+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '" +
        "+(el.getAttribute('aria-label')||'')+' '+(el.type||'')).toLowerCase();}" +
        "catch(e){return '';}}" +
        "function seen(el){try{return el.getClientRects().length>0;}catch(e){return false;}}" +
        "function usable(el,v){" +
        "if(!el||el.disabled||el.readOnly)return false;" +
        "if(((el.type||'text')+'').toLowerCase()==='hidden')return false;" +
        "if(v){var s=el.value||'';if(!s||s.length>200)return false;}" +
        "return seen(el);}" +
        "function pwField(v){" +
        "var all=document.querySelectorAll('input[type=password],input[data-bb-pw=\"1\"]');" +
        "var cur=null,first=null,fb=null;" +
        "for(var i=0;i<all.length;i++){var el=all[i];" +
        "if(!usable(el,v))continue;" +
        "el.setAttribute('data-bb-pw','1');" +
        "var h=hint(el);" +
        "if(/confirm|repeat|retype|verify/.test(h))continue;" +
        "if(!fb)fb=el;" +
        "if(/current|old/.test(h)){cur=el;break;}" +
        "if(!first)first=el;}" +
        "return cur||first||fb;}" +
        "function userField(pw,v){" +
        "var all=document.querySelectorAll('input');" +
        "var idx=-1,i,el,ty,h;" +
        "for(i=0;i<all.length;i++)if(all[i]===pw){idx=i;break;}" +
        "var bh=null,before=null,ah=null,after=null;" +
        "for(i=0;i<all.length;i++){" +
        "el=all[i];if(el===pw||el.getAttribute('data-bb-pw')==='1')continue;" +
        "ty=(el.getAttribute('type')||'text').toLowerCase();" +
        "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;" +
        "if(!usable(el,v))continue;" +
        "h=hint(el);" +
        "if(/search|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;" +
        "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);" +
        "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}" +
        "return bh||before||ah||after||null;}" +
        "function capture(){" +
        "var pw=pwField(true);if(!pw)return false;" +
        "var p=pw.value||'';if(!p||p.length>200)return false;" +
        "var uf=userField(pw,true);" +
        "var u=uf?((uf.value||'').trim()):'';" +
        "cachedP=p;if(u)cachedU=u;" +
        "return true;}" +
        "function report(){" +
        "capture();" +
        "var p=cachedP,u=cachedU;" +
        "if(!p||p.length>200)return;" +
        "var k=u+'\\u0001'+p;if(k===last)return;last=k;" +
        "try{if(window.BBCreds)window.BBCreds.offer(u,p);}catch(e){}}" +
        "document.addEventListener('input',function(e){" +
        "var t=e.target;if(t&&t.tagName==='INPUT'){if(((t.type||'').toLowerCase())==='password')t.setAttribute('data-bb-pw','1');capture();}},true);" +
        "document.addEventListener('change',capture,true);" +
        "document.addEventListener('submit',function(){capture();report();setTimeout(report,150);},true);" +
        "document.addEventListener('keydown',function(e){" +
        "if(e.keyCode===13||e.key==='Enter'){capture();report();setTimeout(report,400);}},true);" +
        "document.addEventListener('click',function(e){" +
        "var t=e.target,form=false,s='',n=0;" +
        "while(t&&t!==document&&n<4){" +
        "if(t.tagName==='FORM')form=true;" +
        "try{s+=' '+(t.innerText||'').slice(0,120)+' '" +
        "+(t.getAttribute('aria-label')||'')+' '+(t.getAttribute('type')||'')+' '" +
        "+(t.id||'')+' '+(typeof t.className==='string'?t.className:'');}catch(e2){}" +
        "t=t.parentNode;n++;}" +
        "s=s.toLowerCase();" +
        "if(!form&&!/log.?in|sign.?in|sign.?up|continue|next|submit|enter|লগইন/.test(s))return;" +
        "capture();setTimeout(report,150);setTimeout(report,800);},true);" +
        "try{var op=history.pushState,or=history.replaceState;" +
        "history.pushState=function(){report();return op.apply(this,arguments);};" +
        "history.replaceState=function(){report();return or.apply(this,arguments);};}catch(e){}" +
        "window.addEventListener('pagehide',report,true);" +
        "window.addEventListener('beforeunload',report,true);" +
        "document.addEventListener('visibilitychange',function(){" +
        "if(document.visibilityState==='hidden')report();},true);" +
        "})();"

    fun fillScript(user: String?, pass: String?): String {
        val u = JSONObject.quote(user ?: "")
        val p = JSONObject.quote(pass ?: "")
        return "(function(u,p){" +
            "function set(el,v){" +
            "if(!el)return;" +
            "try{var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');" +
            "if(d&&d.set)d.set.call(el,v);else el.value=v;}catch(e){el.value=v;}" +
            "try{el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));}" +
            "catch(e){try{var ev=document.createEvent('HTMLEvents');" +
            "ev.initEvent('input',true,true);el.dispatchEvent(ev);" +
            "ev=document.createEvent('HTMLEvents');ev.initEvent('change',true,true);" +
            "el.dispatchEvent(ev);}catch(e2){}}}" +
            "function hint(el){try{return ((el.getAttribute('autocomplete')||'')+' '" +
            "+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '" +
            "+(el.getAttribute('aria-label')||'')+' '+(el.type||'')).toLowerCase();}" +
            "catch(e){return '';}}" +
            "function seen(el){try{return el.getClientRects().length>0;}catch(e){return false;}}" +
            "function usable(el){" +
            "if(!el||el.disabled||el.readOnly)return false;" +
            "if(((el.type||'text')+'').toLowerCase()==='hidden')return false;" +
            "return seen(el);}" +
            "function pwField(){" +
            "var all=document.querySelectorAll('input[type=password]');" +
            "var cur=null,first=null,fb=null;" +
            "for(var i=0;i<all.length;i++){var el=all[i];" +
            "if(!usable(el))continue;" +
            "var h=hint(el);" +
            "if(/confirm|repeat|retype|verify/.test(h))continue;" +
            "if(!fb)fb=el;" +
            "if(/current|old/.test(h)){cur=el;break;}" +
            "if(!first)first=el;}" +
            "return cur||first||fb;}" +
            "function userField(pw){" +
            "var all=document.querySelectorAll('input');" +
            "var idx=-1,i,el,ty,h;" +
            "for(i=0;i<all.length;i++)if(all[i]===pw){idx=i;break;}" +
            "var bh=null,before=null,ah=null,after=null;" +
            "for(i=0;i<all.length;i++){" +
            "el=all[i];if(el===pw)continue;" +
            "ty=(el.getAttribute('type')||'text').toLowerCase();" +
            "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;" +
            "if(!usable(el))continue;" +
            "h=hint(el);" +
            "if(/search|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;" +
            "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);" +
            "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}" +
            "return bh||before||ah||after||null;}" +
            "var pw=pwField();" +
            "if(pw){" +
            "var un=userField(pw);" +
            "if(un)set(un,u);" +
            "set(pw,p);" +
            "try{pw.focus();}catch(e){}" +
            "return 'ok';}" +
            "var only=userField(null);" +
            "if(only){set(only,u);return 'user';}" +
            "return 'none';" +
            "})($u,$p);"
    }

    fun detectScript(): String = "(function(){" +
        "if(window.__bbCredLogin)return;window.__bbCredLogin=true;" +
        "var sent=false,obs=null;" +
        "function has(){" +
        "var all=document.querySelectorAll('input[type=password]');" +
        "for(var i=0;i<all.length;i++){var el=all[i];" +
        "if(el.disabled)continue;" +
        "var r=null;try{r=el.getClientRects();}catch(e){}" +
        "if(r&&r.length>0)return true;}" +
        "return false;}" +
        "function check(){" +
        "if(sent||!has())return;" +
        "sent=true;" +
        "if(obs){try{obs.disconnect();}catch(e){}obs=null;}" +
        "try{if(window.BBCreds&&window.BBCreds.login)window.BBCreds.login();}catch(e){}}" +
        "function start(){" +
        "check();" +
        "if(sent)return;" +
        "try{obs=new MutationObserver(check);" +
        "obs.observe(document.documentElement,{childList:true,subtree:true});}catch(e){obs=null;}" +
        "setTimeout(function(){if(obs){try{obs.disconnect();}catch(e){}obs=null;}},10000);}" +
        "setTimeout(start,250);" +
        "document.addEventListener('focusin',check,true);" +
        "document.addEventListener('click',check,true);" +
        "})();"

    fun loginQuery(): String = "(function(){" +
        "var all=document.querySelectorAll('input[type=password]');" +
        "for(var i=0;i<all.length;i++){var el=all[i];" +
        "if(el.disabled)continue;" +
        "var r=null;try{r=el.getClientRects();}catch(e){}" +
        "if(r&&r.length>0)return '1';}" +
        "return '0';})()"

    fun injectSave(web: WebView?) {
        if (web == null) return
        try {
            web.evaluateJavascript(saveScript(), null)
            web.evaluateJavascript(detectScript(), null)
        } catch (_: Exception) {
        }
    }
}
