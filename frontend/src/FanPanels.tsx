import {useState, useEffect, useRef, type FormEvent} from 'react'
import {MessagesSquare, Sparkles, Trophy} from 'lucide-react'
import {api, base, describe, type Answer, type Leader, type Message} from './model'

type Login=()=>boolean

export function Ask({signedIn}:{signedIn:Login}){
  const [question,setQuestion]=useState('')
  const [answer,setAnswer]=useState('')
  const [thinking,setThinking]=useState(false)
  async function ask(q:string){
    setQuestion(q)
    if(!q.trim() || thinking || !signedIn()) return
    setThinking(true)
    setAnswer('Checking the scorebook…')
    try {
      const result=await api<Answer>(base+'ask',{question:q})
      const label=result.source==='groq'?'AI + scorebook':result.source==='rules'?'Scorebook':'Unsupported'
      setAnswer(result.answer+' · '+label+' · #'+result.asOf)
    } catch(e){setAnswer(describe(e))}
    finally {setThinking(false)}
  }
  return <section className="card">
    <h2 className="flex items-center gap-2"><Sparkles size={20}/> Ask the match</h2>
    <p className="hint mt-2">Answers use deliveries recorded in this match.</p>
    <div className="prompts my-4 flex flex-wrap gap-2">
      {['Who is the top scorer?','How many sixes?','Run rate?'].map(q=>
        <button key={q} className="min-h-10 rounded-full border border-emerald-800/20 px-3 text-xs font-semibold text-emerald-800 hover:bg-emerald-50"
          disabled={thinking} onClick={()=>ask(q)}>{q}</button>)}
    </div>
    <form id="questionForm" onSubmit={e=>{e.preventDefault();void ask(question)}} className="flex items-center gap-2">
      <input id="question" aria-label="Match question" value={question} onChange={e=>setQuestion(e.target.value)} placeholder="Ask about the score…" maxLength={250} required/>
      <button className="primary" disabled={thinking}>Ask</button>
    </form>
    <p id="answer" role="status" className="mt-3 rounded-xl bg-emerald-50 p-3 text-sm empty:hidden">{answer}</p>
  </section>
}

export function Chat({state,signedIn,messages,mergeChat}:{state:string;signedIn:Login;messages:Message[];mergeChat:(rows:Message[])=>void}){
  const [text,setText]=useState('')
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const scroll=useRef<HTMLDivElement>(null)
  useEffect(()=>{if(scroll.current) scroll.current.scrollTop=scroll.current.scrollHeight},[messages])
  async function send(e:FormEvent){
    e.preventDefault()
    if(!signedIn() || busy) return
    setBusy(true)
    setError('')
    try {
      mergeChat([await api<Message>(base+'chat',{text})])
      setText('')
    } catch(e){ setError(describe(e)) }
    finally {setBusy(false)}
  }
  return <section className="card">
    <h2 className="flex items-center gap-2"><MessagesSquare size={20}/> Fan chat</h2>
    <p className="hint mt-2">Keep it friendly · 5 messages per 10 seconds</p>
    <div ref={scroll} tabIndex={0} role="log" aria-label="Fan messages" className="my-4 grid max-h-72 gap-3 overflow-auto text-sm wrap-anywhere">
      {state && <p role="status">{state}</p>}
      {!state && !messages.length && <p>Start the conversation.</p>}
      {messages.map(m=><p key={m.id}><b className="mr-2 text-emerald-800">{m.name}</b>{m.text}</p>)}
    </div>
    <form id="chatForm" onSubmit={send} className="flex gap-2">
      <input aria-label="Chat message" id="message" value={text} onChange={e=>setText(e.target.value)} maxLength={240} placeholder="Cheer for your team…" required/>
      <button className="primary" disabled={busy}>{busy?'Sending…':'Send'}</button>
    </form>
    {error && <p className="error mt-2" role="alert">{error}</p>}
  </section>
}

export function Board({state,leaders,myId}:{state:string;leaders:Leader[];myId?:number}){
  return <section className="card">
    <h2 className="flex items-center gap-2"><Trophy size={20}/> Leaderboard</h2>
    <p className="hint mt-2">All rounds · Points from settled overs</p>
    {state && <p role="status" className="hint mt-4">{state}</p>}
    {!state && !leaders.length && <p className="mt-4 text-sm">The first result appears when a predicted over ends.</p>}
    <ol className="mt-3 max-h-96 divide-y divide-emerald-950/10 overflow-auto">
      {leaders.map((row,i)=><li key={row.userId} className="flex items-center gap-3 py-3 text-sm">
        <span className="font-bold text-emerald-700">{i+1}</span>
        <span className="flex-1 wrap-anywhere">{row.name}{myId===row.userId?' (you)':''}</span>
        <b>{row.points} pts</b>
      </li>)}
    </ol>
  </section>
}
