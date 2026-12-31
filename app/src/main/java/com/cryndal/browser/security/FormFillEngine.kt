/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import org.json.JSONObject

sealed interface FormFillTrustDecision {
    data class Allowed(val origin: String) : FormFillTrustDecision
    data class Blocked(val reasonKey: String) : FormFillTrustDecision
}

/**
 * Security gate and safe one-tap DOM autofill script generator for Cryndal FormFill.
 * Never fills automatically — always requires explicit user tap — and blocks untrusted
 * websites (HTTP, SSL error pages, Cryndal Shield warnings, non-http pages).
 */
object FormFillEngine {

    fun checkTrust(
        url: String?,
        sslErrorOrigin: String?,
        shieldVerdict: ShieldVerdict?
    ): FormFillTrustDecision {
        val parsed = Creds.parseOrigin(url)
            ?: return FormFillTrustDecision.Blocked("ফর্ম পূরণের জন্য বৈধ ওয়েবসাইট খুলুন।")
        if (parsed.scheme != "https") {
            return FormFillTrustDecision.Blocked("নিরাপত্তার জন্য সাধারণ HTTP সাইটে ব্যক্তিগত তথ্য পূরণ বন্ধ রাখা হয়েছে।")
        }
        if (sslErrorOrigin != null && sslErrorOrigin == parsed.origin) {
            return FormFillTrustDecision.Blocked("এই সাইটের SSL সার্টিফিকেটে সমস্যা আছে — ব্যক্তিগত তথ্য পূরণ নিরাপদ নয়।")
        }
        if (shieldVerdict != null && shieldVerdict.shouldWarn) {
            return FormFillTrustDecision.Blocked("Cryndal Shield এই সাইটটি ঝুঁকিপূর্ণ হিসেবে চিহ্নিত করেছে। তথ্য পূরণ বন্ধ রাখা হয়েছে।")
        }
        return FormFillTrustDecision.Allowed(parsed.origin)
    }

    /**
     * Generates a safe, explicit-trigger autofill script that fills only visible, editable,
     * same-origin form fields matching personal info attributes (never password/card/OTP/CVV).
     */
    fun buildFillScript(expectedOrigin: String, profile: FormFillProfile): String {
        val exp = JSONObject.quote(expectedOrigin)
        val payload = JSONObject()
            .put("fullName", profile.fullName)
            .put("email", profile.email)
            .put("phone", profile.phone)
            .put("address", profile.address)
            .put("city", profile.city)
            .put("postalCode", profile.postalCode)
            .put("country", profile.country)
            .toString()

        return "(function(exp,data){" +
            "try{" +
            "if(window!==window.top)return 'blocked';" +
            "if(!window.location||window.location.origin!==exp||window.location.protocol!=='https:')return 'blocked';" +
            "}catch(e){return 'blocked';}" +
            "function ownerForm(el){" +
            "var fid=el.getAttribute('form');if(fid){var f=document.getElementById(fid);if(f&&f.tagName==='FORM')return f;}" +
            "var p=el.parentNode;while(p){if(p.tagName==='FORM')return p;p=p.parentNode;}return el.form||null;}" +
            "function okAction(raw){if(!raw)return true;var t=String(raw).trim();if(!t)return true;" +
            "try{var u=new URL(t,document.baseURI);return u.protocol==='https:'&&u.origin===exp;}catch(e){return false;}}" +
            "function safeForm(el){if(el.hasAttribute&&el.hasAttribute('formaction')&&!okAction(el.getAttribute('formaction')))return false;" +
            "var f=ownerForm(el);if(!f)return true;return okAction(f.getAttribute('action'));}" +
            "function setVal(el,val){if(!val)return false;" +
            "try{var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;" +
            "var d=Object.getOwnPropertyDescriptor(proto,'value');if(d&&d.set)d.set.call(el,val);else el.value=val;}catch(e){el.value=val;}" +
            "try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}return true;}" +
            "var nameParts=(data.fullName||'').trim().split(/\\s+/);" +
            "var firstName=nameParts[0]||'';" +
            "var lastName=nameParts.length>1?nameParts.slice(1).join(' '):'';" +
            "var filled=0;" +
            "var els=document.querySelectorAll('input,textarea');" +
            "for(var i=0;i<els.length;i++){" +
            "var el=els[i];if(!el||el.disabled||el.readOnly)continue;" +
            "var ty=((el.getAttribute('type')||'text')+'').toLowerCase();" +
            "if(ty==='hidden'||ty==='password'||ty==='checkbox'||ty==='radio'||ty==='file'||ty==='submit'||ty==='button')continue;" +
            "var r=null;try{r=el.getClientRects();}catch(e){}if(!r||r.length===0)continue;" +
            "if(!safeForm(el))continue;" +
            "var ac=(el.getAttribute('autocomplete')||'').toLowerCase();" +
            "var h=(ac+' '+(el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '+(el.getAttribute('aria-label')||'')).toLowerCase();" +
            "if(/password|passwd|cc-|card|cvv|cvc|csc|iban|routing|ssn|otp|pin|captcha|search|query|coupon|promo/.test(h))continue;" +
            "var v='';" +
            "if(ty==='email'||/\\bemail\\b|e-mail/.test(h)){v=data.email;}" +
            "else if(ty==='tel'||/\\btel\\b|phone|mobile|cell|contact.?num/.test(h)){v=data.phone;}" +
            "else if(/postal|zip|post.?code|pincode/.test(h)){v=data.postalCode;}" +
            "else if(/address-level2|\\bcity\\b|\\btown\\b/.test(h)){v=data.city;}" +
            "else if(/country-name|\\bcountry\\b/.test(h)){v=data.country;}" +
            "else if(/street-address|address-line1|\\baddress\\b|\\bstreet\\b/.test(h)){v=data.address;}" +
            "else if(/given-name|first.?name|fname/.test(h)){v=firstName;}" +
            "else if(/family-name|last.?name|lname|surname/.test(h)){v=lastName;}" +
            "else if(/\\bname\\b|full.?name|recipient/.test(h)){v=data.fullName;}" +
            "if(v&&setVal(el,v))filled++;}" +
            "return String(filled);" +
            "})($exp,$payload);"
    }
}
