export interface WindowKey { roundId:number; innings:number; over:number }
export interface Score {
  team:string; innings:number; roundId:number; runs:number; wickets:number
  legalBalls:number; overs:string; runRate:number; target:number|null
  marks:string[]; overRuns:number; result:string; finished:boolean
}
export interface Ball extends WindowKey {
  type:'ball'; seq:number; ts:number; ball:number; outcome:string; runs:number; batRuns:number
  legal:boolean; wicket:boolean; batter:string; bowler:string; score:Score; next:WindowKey
  commentary:string; source:string
}
export interface Match {
  seq:number; score:Score; next:WindowKey; teams:string[]; recent:Ball[]
  oversLimit:number; commentaryMode:string
}
export interface UserSession {token:string; user:{id:number; name:string; email:string; role:string}}
export interface Pick extends WindowKey {bucket:string; points:number|null; actual:number|null; void:boolean}
export interface Message {id:number; name:string; text:string}
export interface Leader {userId:number; name:string; points:number; played:number}
export interface Answer {answer:string; asOf:number; source:string}
export type Frame = Ball | (Message & {type:'chat'}) | {type:'leaderboard'; leaderboard:Leader[]}
  | {type:'commentary'; ballSeq:number; text:string; source:string}
  | {type:'caught_up'; through:number} | {type:'reset'}

export const base='/api/matches/demo/'
export async function api<T>(path:string, body?:object):Promise<T> {
  const token=readSession()?.token
  const headers=new Headers()
  if (token) headers.set('Authorization','Bearer '+token)
  if (body) headers.set('Content-Type','application/json')
  const resp=await fetch(path,{method:body?'POST':'GET',headers,cache:'no-store',
    body:body ? JSON.stringify(body) : undefined, signal:AbortSignal.timeout(12000)})
  const data=await resp.json().catch(()=>null)
  if (resp.status===401 && token && token===readSession()?.token) window.dispatchEvent(new Event('expired'))
  if (!resp.ok || !data) throw Error(data?.detail || 'Connection failed. Please retry.')
  return data as T
}
export function readSession():UserSession|null {
  try { return JSON.parse(sessionStorage.getItem('fan') || 'null') } catch { return null }
}
export const same=(a:WindowKey,b:WindowKey)=>a.roundId===b.roundId && a.innings===b.innings && a.over===b.over
export const describe=(e:unknown)=>e instanceof Error ? e.message : 'Please try again.'
