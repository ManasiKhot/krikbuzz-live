import {useState, useEffect} from 'react'
import {createRoot} from 'react-dom/client'
import {Account} from './Account'
import {Scoreboard,Feed} from './Scoreboard'
import {Predictions} from './Predictions'
import {Chat,Ask,Board} from './FanPanels'
import {readSession, type UserSession} from './model'
import {useMatch} from './useMatch'
import './style.css'

const tabs={feed:'Feed',ask:'Ask',chat:'Fan chat',board:'Ranks'}
type Tab=keyof typeof tabs
const wide=matchMedia('(min-width: 56rem)')

function App(){
  const {match,status,leaders,messages,mergeChat,chatState,boardState,settled,recap,error}=useMatch()
  const [session,setSession]=useState(readSession)
  const [dialog,openDialog]=useState(false)
  const [desktop,setDesktop]=useState(wide.matches)
  const [tab,select]=useState<Tab>(wide.matches?'ask':'feed')
  const active=desktop && tab==='feed'?'ask':tab
  function save(data:UserSession|null){
    if(data) sessionStorage.setItem('fan',JSON.stringify(data))
    else sessionStorage.removeItem('fan')
    setSession(data)
  }
  function signedIn(){
    if(!session) openDialog(true)
    return !!session
  }
  useEffect(()=>{
    function resize(){setDesktop(wide.matches)}
    function expired(){save(null);openDialog(true)}
    wide.addEventListener('change',resize)
    window.addEventListener('expired',expired)
    return ()=>{
      wide.removeEventListener('change',resize)
      window.removeEventListener('expired',expired)
    }
  },[])
  return <>
    <header className="border-b border-slate-200 bg-white">
      <div className="wrap flex min-h-16 flex-wrap items-center gap-2 py-2 sm:h-[72px] sm:gap-5">
        <h1 className="flex items-center gap-1 text-base min-[360px]:text-lg font-bold tracking-tight sm:text-2xl">
          <img width="32" height="32" src="/icon.svg" alt="" className="mr-1"/>Krikbuzz <span className="text-emerald-700">Live</span>
        </h1>
        <span id="status" role="status" className={'ml-auto flex items-center gap-2 text-xs font-bold '+(status==='Live'?'text-emerald-700':'text-amber-800')}>
          <span className="size-2 rounded-full bg-current ring-4 ring-emerald-50"/>{status}
        </span>
        <button id="account" className="primary max-w-[24vw] max-[360px]:px-2 truncate" onClick={()=>openDialog(true)}>{session?.user.name || 'Sign in'}</button>
      </div>
    </header>
    <main className="wrap pb-10">
      <div className="my-4 flex items-center justify-between gap-3 sm:my-5">
        <b>Match centre</b><p className="hint">T5 · Simulated match {match?.score.roundId}</p>
      </div>
      {error && <p role="alert" className="mb-3 rounded-xl bg-amber-50 p-3 text-sm text-amber-900">{error}</p>}
      {recap && <p role="status" id="recap" className="mb-3 rounded-xl bg-lime-100 p-3 text-sm font-semibold">{recap}</p>}
      {match ? <div className="layout">
        <Scoreboard match={match} status={status}/>
        <Predictions key={session?.user.id || 0} next={match.next} round={match.score.roundId}
          live={status==='Live'} session={session} settled={settled} login={()=>openDialog(true)}
          viewRanks={()=>{select('board');document.getElementById('nav-board')?.focus()}}/>
        <nav aria-label="Match sections" className="sticky top-1 z-10 flex gap-1 rounded-2xl border border-slate-200 bg-white p-1 min-[56rem]:static">
          {(Object.keys(tabs) as Tab[]).filter(t=>t!=='feed' || !desktop).map(t=>
            <button id={'nav-'+t} data-tab={t} aria-pressed={active===t} key={t} onClick={()=>select(t)}
              className="min-h-11 flex-1 rounded-xl text-sm font-semibold text-slate-600 hover:bg-slate-50 aria-pressed:bg-emerald-100 aria-pressed:text-emerald-950">
              {tabs[t]}
            </button>)}
        </nav>
        <div className="feed" hidden={!desktop && active!=='feed'}><Feed match={match}/></div>
        <div className="panels" hidden={active==='feed'}>
          <div hidden={active!=='ask'}><Ask key={match.score.roundId} signedIn={signedIn}/></div>
          {active==='chat' && <Chat state={chatState} signedIn={signedIn} messages={messages} mergeChat={mergeChat}/>}
          {active==='board' && <Board state={boardState} leaders={leaders} myId={session?.user.id}/>}
        </div>
      </div> : <div className="card" role="status">{error?'Waiting for the match server…':'Loading the scorecard…'}</div>}
      <footer className="mt-6 flex flex-wrap justify-between gap-2 text-xs text-slate-600">
        <span>Demo · 5 overs per side</span>
        <span>{match?.recent.some(b=>b.source==='groq')?'AI calls · '+match.commentaryMode:'Factual calls · local rules'}</span>
      </footer>
    </main>
    {dialog && <Account session={session} save={save} close={()=>openDialog(false)}/>}
  </>
}
createRoot(document.getElementById('root')!).render(<App/>)
if(import.meta.env.PROD && 'serviceWorker' in navigator){
  navigator.serviceWorker.register('/sw.js').catch(()=>console.warn('Offline mode unavailable.'))
}
