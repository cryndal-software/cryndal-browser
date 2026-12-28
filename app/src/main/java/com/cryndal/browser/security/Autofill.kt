/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.webkit.WebView
import org.json.JSONObject

object Autofill {

    private fun originAndFormGuardJs(expectedOriginLiteral: String): String =
        "function okOrigin(){" +
            "try{" +
            "if(window!==window.top)return false;" +
            "if(!window.location||window.location.origin!==$expectedOriginLiteral)return false;" +
            "if($expectedOriginLiteral.indexOf('https://')===0&&window.location.protocol!=='https:')return false;" +
            "return true;" +
            "}catch(e){return false;}}" +
            "function ownerForm(el){" +
            "if(!el)return null;" +
            "try{" +
            "var fid=el.getAttribute('form');" +
            "if(fid){var f=document.getElementById(fid);if(f&&f.tagName==='FORM')return f;}" +
            "var p=el.parentNode;" +
            "while(p){if(p.tagName==='FORM')return p;p=p.parentNode;}" +
            "if(el.form&&el.form.tagName==='FORM')return el.form;" +
            "}catch(e){}return null;}" +
            "function okActionUrl(raw){" +
            "if(raw===null||raw===undefined)return true;" +
            "var t=String(raw).trim();" +
            "if(!t)return true;" +
            "try{" +
            "var u=new URL(t,document.baseURI);" +
            "if(u.protocol!=='http:'&&u.protocol!=='https:')return false;" +
            "if($expectedOriginLiteral.indexOf('https://')===0&&u.protocol!=='https:')return false;" +
            "return u.origin===$expectedOriginLiteral;" +
            "}catch(e){return false;}}" +
            "function safeForm(el){" +
            "if(!okOrigin())return false;" +
            "if(el&&el.hasAttribute&&el.hasAttribute('formaction')&&!okActionUrl(el.getAttribute('formaction')))return false;" +
            "var f=ownerForm(el);" +
            "if(!f)return true;" +
            "try{" +
            "if(!okActionUrl(f.getAttribute('action')))return false;" +
            "var btns=f.querySelectorAll('[formaction]');" +
            "for(var j=0;j<btns.length;j++){if(!okActionUrl(btns[j].getAttribute('formaction')))return false;}" +
            "var fid=f.id;" +
            "if(fid){" +
            "var ext=document.querySelectorAll('[form][formaction]');" +
            "for(var k=0;k<ext.length;k++){" +
            "if(ext[k].getAttribute('form')===fid&&!okActionUrl(ext[k].getAttribute('formaction')))return false;}" +
            "}" +
            "return true;" +
            "}catch(e){return false;}}"

    fun saveScript(token: String, expectedOrigin: String): String {
        val tok = JSONObject.quote(token)
        val exp = JSONObject.quote(expectedOrigin)
        return "(function(tok,exp){" +
            originAndFormGuardJs("exp") +
            "if(!okOrigin())return;" +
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
            "var pf=ownerForm(pw);" +
            "for(i=0;i<all.length;i++){" +
            "el=all[i];if(el===pw||el.getAttribute('data-bb-pw')==='1')continue;" +
            "if(pf&&ownerForm(el)!==pf)continue;" +
            "ty=(el.getAttribute('type')||'text').toLowerCase();" +
            "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;" +
            "if(!usable(el,v))continue;" +
            "h=hint(el);" +
            "if(/search|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;" +
            "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);" +
            "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}" +
            "return bh||before||ah||after||null;}" +
            "function capture(){" +
            "if(!okOrigin())return false;" +
            "var pw=pwField(true);if(!pw||!safeForm(pw))return false;" +
            "var p=pw.value||'';if(!p||p.length>200)return false;" +
            "var uf=userField(pw,true);" +
            "var u=uf?((uf.value||'').trim()):'';" +
            "cachedP=p;if(u)cachedU=u;" +
            "return true;}" +
            "function report(){" +
            "if(!okOrigin())return;" +
            "capture();" +
            "var p=cachedP,u=cachedU;" +
            "if(!p||p.length>200)return;" +
            "var k=u+'\\u0001'+p;if(k===last)return;last=k;" +
            "try{if(window.BBCreds&&window.BBCreds.offer)window.BBCreds.offer(tok,u,p);}catch(e){}}" +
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
            "})($tok,$exp);"
    }

    private const val LOGIN_USER_MATCH_JS =
        "function isLoginUserField(el){" +
            "if(!el||el.disabled||el.readOnly||!safeForm(el))return false;" +
            "var ty=(el.getAttribute('type')||'text').toLowerCase();" +
            "if(ty!=='text'&&ty!=='email'&&ty!=='tel')return false;" +
            "var r=null;try{r=el.getClientRects();}catch(e){}" +
            "if(!r||r.length===0)return false;" +
            "var ac=(el.getAttribute('autocomplete')||'').toLowerCase();" +
            "var h=(ac+' '+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '+(el.getAttribute('aria-label')||'')).toLowerCase();" +
            "if(/search|newsletter|subscribe|promo|coupon|captcha|otp|code|zip|postal|address|amount|quantity|comment|reply|subject|title/.test(h))return false;" +
            "if(/\\busername\\b|\\bwebauthn\\b/.test(ac))return true;" +
            "var f=ownerForm(el);" +
            "if(f){" +
            "var fh=((f.getAttribute('action')||'')+' '+(f.id||'')+' '+(typeof f.className==='string'?f.className:'')+' '+(f.getAttribute('aria-label')||'')).toLowerCase();" +
            "if(/newsletter|subscribe|search|contact|comment|checkout|billing|shipping/.test(fh))return false;" +
            "if(ty==='email'&&/login|log-in|signin|sign-in|auth|account|session|identifier/.test(fh+' '+h))return true;" +
            "}" +
            "if(/\\bemail\\b/.test(ac)&&/login|signin|sign-in|account|identifier|session|auth/.test(h))return true;" +
            "return false;}"

    fun fillScript(
        expectedOrigin: String,
        user: String?,
        pass: String?,
        mode: String = "both"
    ): String {
        val exp = JSONObject.quote(expectedOrigin)
        val u = JSONObject.quote(user ?: "")
        val p = JSONObject.quote(pass ?: "")
        val m = JSONObject.quote(
            when (mode) {
                "user", "pass" -> mode
                else -> "both"
            }
        )
        return "(function(exp,u,p,mode){" +
            originAndFormGuardJs("exp") +
            "if(!okOrigin())return 'blocked';" +
            "function set(el,v){" +
            "if(!el)return;" +
            "try{var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');" +
            "if(d&&d.set)d.set.call(el,v);else el.value=v;}catch(e){el.value=v;}" +
            "try{el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));" +
            "el.dispatchEvent(new Event('blur',{bubbles:true}));}" +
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
            "if(!usable(el)||!safeForm(el))continue;" +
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
            "var pf=ownerForm(pw);" +
            "for(i=0;i<all.length;i++){" +
            "el=all[i];if(el===pw)continue;" +
            "if(pf&&ownerForm(el)!==pf)continue;" +
            "ty=(el.getAttribute('type')||'text').toLowerCase();" +
            "if(ty!=='text'&&ty!=='email'&&ty!=='tel')continue;" +
            "if(!usable(el)||!safeForm(el))continue;" +
            "h=hint(el);" +
            "if(/search|newsletter|subscribe|captcha|otp|code|zip|postal|address|amount|quantity/.test(h))continue;" +
            "var good=/user|email|e-mail|login|account|phone|mobile|uname|userid|identifier|signin|sign-in/.test(h);" +
            "if(idx<0||i<idx){if(good)bh=el;before=el;}else{if(good&&!ah)ah=el;else if(!after)after=el;}}" +
            "return bh||before||ah||after||null;}" +
            LOGIN_USER_MATCH_JS +
            "function stepUserField(){" +
            "var all=document.querySelectorAll('input');" +
            "for(var i=0;i<all.length;i++){if(isLoginUserField(all[i]))return all[i];}" +
            "return userField(null);}" +
            "var pw=pwField();" +
            "if(mode==='user'){" +
            "var target=pw?userField(pw):stepUserField();" +
            "if(target&&safeForm(target)){set(target,u);try{target.focus();}catch(e){}return 'user';}" +
            "return 'none';}" +
            "if(mode==='pass'){" +
            "if(pw&&safeForm(pw)){set(pw,p);try{pw.focus();}catch(e){}return 'ok';}" +
            "return 'none';}" +
            "if(pw){" +
            "if(!safeForm(pw))return 'blocked';" +
            "var un=userField(pw);" +
            "if(un&&safeForm(un)&&u)set(un,u);" +
            "set(pw,p);" +
            "try{pw.focus();}catch(e){}" +
            "return 'ok';}" +
            "var only=stepUserField();" +
            "if(only&&safeForm(only)&&u){set(only,u);try{only.focus();}catch(e){}return 'user';}" +
            "return 'none';" +
            "})($exp,$u,$p,$m);"
    }

    fun detectScript(token: String, expectedOrigin: String): String {
        val tok = JSONObject.quote(token)
        val exp = JSONObject.quote(expectedOrigin)
        return "(function(tok,exp){" +
            originAndFormGuardJs("exp") +
            "if(!okOrigin())return;" +
            "if(window.__bbCredLogin)return;window.__bbCredLogin=true;" +
            "var sent=false,obs=null;" +
            LOGIN_USER_MATCH_JS +
            "function has(){" +
            "if(!okOrigin())return false;" +
            "var all=document.querySelectorAll('input[type=password]');" +
            "for(var i=0;i<all.length;i++){var el=all[i];" +
            "if(el.disabled||!safeForm(el))continue;" +
            "var r=null;try{r=el.getClientRects();}catch(e){}" +
            "if(r&&r.length>0)return true;}" +
            "var inputs=document.querySelectorAll('input[autocomplete],input[type=email]');" +
            "for(var j=0;j<inputs.length;j++){if(isLoginUserField(inputs[j]))return true;}" +
            "return false;}" +
            "function check(){" +
            "if(sent||!has())return;" +
            "sent=true;" +
            "if(obs){try{obs.disconnect();}catch(e){}obs=null;}" +
            "try{if(window.BBCreds&&window.BBCreds.login)window.BBCreds.login(tok);}catch(e){}}" +
            "function start(){" +
            "check();" +
            "if(sent)return;" +
            "try{obs=new MutationObserver(check);" +
            "obs.observe(document.documentElement,{childList:true,subtree:true});}catch(e){obs=null;}" +
            "setTimeout(function(){if(obs){try{obs.disconnect();}catch(e){}obs=null;}},10000);}" +
            "setTimeout(start,250);" +
            "document.addEventListener('focusin',check,true);" +
            "document.addEventListener('click',check,true);" +
            "})($tok,$exp);"
    }

    fun loginQuery(expectedOrigin: String): String {
        val exp = JSONObject.quote(expectedOrigin)
        return "(function(exp){" +
            originAndFormGuardJs("exp") +
            "if(!okOrigin())return '0';" +
            LOGIN_USER_MATCH_JS +
            "var all=document.querySelectorAll('input[type=password]');" +
            "for(var i=0;i<all.length;i++){var el=all[i];" +
            "if(el.disabled||!safeForm(el))continue;" +
            "var r=null;try{r=el.getClientRects();}catch(e){}" +
            "if(r&&r.length>0)return '1';}" +
            "var inputs=document.querySelectorAll('input[autocomplete],input[type=email]');" +
            "for(var j=0;j<inputs.length;j++){if(isLoginUserField(inputs[j]))return '1';}" +
            "return '0';})($exp)"
    }

    fun injectSave(web: WebView?, token: String, expectedOrigin: String) {
        if (web == null || token.isEmpty() || expectedOrigin.isEmpty()) return
        try {
            web.evaluateJavascript(saveScript(token, expectedOrigin), null)
            web.evaluateJavascript(detectScript(token, expectedOrigin), null)
        } catch (_: Exception) {
        }
    }
}
