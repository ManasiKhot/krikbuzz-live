import {useEffect, useState} from 'react'
import {ArrowUpRight, Target} from 'lucide-react'
import {api, base, describe, same, type Pick, type WindowKey, type UserSession} from './model'

interface Props {
  next:WindowKey; round:number; live:boolean; session:UserSession|null; settled:number
  login:()=>void; viewRanks:()=>void
}
export function Predictions({next,round,live,session,settled,login,viewRanks}:Props){
  const [picks,setPicks]=useState<Pick[]>([])
  const [saving,setSaving]=useState(false)
  const [revision,refresh]=useState(0)
  const [error,setError]=useState('')
  useEffect(()=>{
    if(!session || !live) return
    let active=true
    api<{predictions:Pick[]}>(base+'predictions').then(r=>{if(active) setPicks(r.predictions)})
      .catch(e=>{if(active)setError(describe(e))})
    return ()=>{active=false}
  },[session,settled,revision,live])
  const choice=picks.find(p=>same(p,next))
  const previous=picks.find(p=>!same(p,next))
  async function submit(bucket:string) {
    if(!session) return login()
    setSaving(true)
    setError('')
    try {
      await api(base+'predictions',{...next,bucket})
      setPicks(old=>[{...next,bucket,points:null,actual:null,void:false},...old.filter(p=>!same(p,next))])
    } catch(e) { setError(describe(e)) }
    finally { setSaving(false); refresh(r=>r+1) }
  }
  return <section className="card flex flex-col justify-between gap-3">
    <div>
      <div className="flex items-center justify-between gap-2">
        <h2 className="flex items-center gap-2"><Target size={20} className="text-emerald-700"/>Predict the over</h2>
        <b className="rounded-full bg-lime-100 px-3 py-1 text-xs text-emerald-900">+10 pts</b>
      </div>
      <p className="hint mt-2">{next.roundId!==round?'Next match · ':''}Innings {next.innings} · Over {next.over} · How many runs?</p>
    </div>
    <div>
      <div className="grid grid-cols-3 gap-2">
        {['0-5','6-10','11+'].map(b=><button key={b} disabled={!!choice||!live||saving}
          data-bucket={b} aria-pressed={choice?.bucket===b} onClick={()=>submit(b)}
          className="min-h-12 rounded-xl border border-emerald-800/25 text-lg font-bold enabled:hover:bg-emerald-50 aria-pressed:bg-emerald-950 aria-pressed:text-lime-200">{b.replace('-','–')}</button>)}
      </div>
      <p id="pickState" role="status" className="hint mt-2">{!live?'Waiting for a live connection…':choice?
        'Saved · '+choice.bucket+' runs. Results after the over.':saving?'Saving…':'One pick per over · 3 pts for an adjacent range'}</p>
      {error && <p role="alert" className="error">{error}</p>}
    </div>
    <div className="border-t border-emerald-950/10 pt-2">
      <div className="flex items-center justify-between gap-1"><b className="text-sm">Last prediction</b>
        <button className="link flex items-center gap-0.5" onClick={viewRanks}>Leaderboard<ArrowUpRight size={15}/></button>
      </div>
      <p className="hint">{previous?
        'Over '+previous.over+' · '+previous.bucket+' · '+(previous.void?'Cancelled':previous.points===null?'In progress':previous.actual+' runs · +'+previous.points+' pts'):
        session?'Choose a range to start scoring.':'Sign in to track your points.'}</p>
    </div>
  </section>
}
