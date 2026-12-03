@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.rchdliang.copymanga_neo.data.backup

import kotlinx.coroutines.await
import kotlin.io.encoding.Base64
import kotlin.js.Promise
import kotlin.js.JsString

@JsFun("""async (encode,text,password,rounds) => {
    const raw=Uint8Array.from(atob(text),c=>c.charCodeAt(0)), subtle=crypto.subtle;
    const salt=encode?crypto.getRandomValues(new Uint8Array(16)):raw.slice(1,17);
    const iv=encode?crypto.getRandomValues(new Uint8Array(16)):raw.slice(17,33);
    const base=await subtle.importKey('raw',new TextEncoder().encode(password),'PBKDF2',false,['deriveBits']);
    const keys=new Uint8Array(await subtle.deriveBits({name:'PBKDF2',salt,iterations:rounds,hash:'SHA-256'},base,512));
    const aes=await subtle.importKey('raw',keys.slice(0,32),'AES-CBC',false,['encrypt','decrypt']);
    const mac=await subtle.importKey('raw',keys.slice(32),{name:'HMAC',hash:'SHA-256'},false,['sign','verify']);
    keys.fill(0);
    let bytes;
    if(encode) {
        const body=new Uint8Array(await subtle.encrypt({name:'AES-CBC',iv},aes,raw));
        bytes=new Uint8Array(65+body.length);bytes[0]=1;bytes.set(salt,1);bytes.set(iv,17);bytes.set(body,33);
        bytes.set(new Uint8Array(await subtle.sign('HMAC',mac,bytes.subarray(0,bytes.length-32))),bytes.length-32);
    } else {
        if(!await subtle.verify('HMAC',mac,raw.slice(-32),raw.slice(0,-32)))throw Error('备份密码错误或登录状态损坏');
        bytes=new Uint8Array(await subtle.decrypt({name:'AES-CBC',iv},aes,raw.slice(33,-32)));
    }
    let result='';for(let i=0;i<bytes.length;i+=8192)result+=String.fromCharCode(...bytes.subarray(i,i+8192));
    return btoa(result);
}""")
private external fun sessionCipher(encode: Boolean, text: String, password: String, rounds: Int): Promise<JsString>

internal actual suspend fun sealSessions(clear: ByteArray, password: String): ByteArray =
    Base64.decode(sessionCipher(true, Base64.encode(clear), password, backupKdfRounds).await().toString())
internal actual suspend fun openSessions(sealed: ByteArray, password: String): ByteArray {
    checkSessionCiphertext(sealed)
    return Base64.decode(sessionCipher(false, Base64.encode(sealed), password, backupKdfRounds).await().toString())
}
