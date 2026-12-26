import {useState, useEffect, useRef, type FormEvent} from 'react'
import {X} from 'lucide-react'
import {api, describe, type UserSession} from './model'

interface Props { session:UserSession|null; save:(s:UserSession|null)=>void; close:()=>void }
export function Account({session,save,close}:Props) {
  const dialog=useRef<HTMLDialogElement>(null)
  const [create,setCreate]=useState(false)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  useEffect(()=>{dialog.current?.showModal()},[])
  async function signIn(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      const body=Object.fromEntries(new FormData(e.currentTarget))
      save(await api<UserSession>('/api/auth/'+(create?'signup':'login'),body))
      dialog.current?.close()
    } catch(e){setError(describe(e))}
    finally {setBusy(false)}
  }
  async function signOut(){
    setBusy(true)
    try { await api('/api/auth/logout',{}) }
    catch { /* Always clear this tab, including an expired token. */ }
    finally {save(null); dialog.current?.close()}
  }
  const title=create?'Create account':'Sign in'
  return <dialog ref={dialog} onClose={close} aria-labelledby="account-title"
    className="m-auto w-[min(92vw,390px)] rounded-3xl p-6 text-emerald-950 shadow-lg backdrop:bg-emerald-950/60">
    <div className="mb-4 flex items-center justify-between">
      <h2 id="account-title">{session?'Your account':title}</h2>
      <button aria-label="Close" className="p-2" onClick={()=>dialog.current?.close()}><X size={20}/></button>
    </div>
    {session?<><p className="mb-5 break-all">{session.user.email}</p><button className="primary" onClick={signOut} disabled={busy}>Sign out</button></>:
      <form className="grid gap-3 text-sm font-medium" onSubmit={signIn}>
        {create && <label>Display name<input id="name" name="name" autoComplete="nickname" maxLength={40} required/></label>}
        <label>Email<input id="email" type="email" name="email" autoComplete="email" maxLength={254} required/></label>
        <label>Password<input id="password" type="password" name="password" autoComplete={create?'new-password':'current-password'} minLength={8} maxLength={128} placeholder="At least 8 characters" required/></label>
        {error && <p className="error" role="alert">{error}</p>}
        <button className="primary" id="authSubmit" disabled={busy}>{busy?'Please wait…':title}</button>
        <button id="switch" type="button" className="link" onClick={()=>{setCreate(!create);setError('')}}>{create?'Already registered? Sign in':'New here? Create account'}</button>
      </form>}
  </dialog>
}
