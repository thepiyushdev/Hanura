const crypto = require('crypto');
const { createClient } = require('@supabase/supabase-js');

const STEP1_MS = 2 * 60 * 1000;        // 2 min
const COOLDOWN_MS = 3 * 60 * 60 * 1000; // 3 hours
const STEP2_MS = 5 * 60 * 1000;        // 5 min

const supabase = createClient(
  process.env.SUPABASE_URL,
  process.env.SUPABASE_SERVICE_KEY
);

const randTarget = () => Math.floor(Math.random() * 7) + 9; // 9 to 15

function makeQuiz() {
  const mode = Math.random();
  let a, b, ans, q;
  if (mode < 0.65) {
    a = Math.floor(Math.random() * 45) + 6;
    b = Math.floor(Math.random() * 45) + 6;
    ans = a + b;
    q = `${a} + ${b} = ?`;
  } else {
    a = Math.floor(Math.random() * 45) + 25;
    b = Math.floor(Math.random() * 20) + 4;
    ans = a - b;
    q = `${a} - ${b} = ?`;
  }
  const opts = new Set([ans]);
  while (opts.size < 4) {
    const delta = Math.floor(Math.random() * 15) - 7;
    if (delta !== 0 && ans + delta > 0) opts.add(ans + delta);
  }
  return {
    q,
    answer: ans,
    options: Array.from(opts).sort(() => Math.random() - 0.5),
    solved: false
  };
}

function verifyInitData(initData) {
  if (!initData || !process.env.BOT_TOKEN) return null;
  try {
    const params = new URLSearchParams(initData);
    const hash = params.get('hash');
    if (!hash) return null;
    params.delete('hash');
    const checkStr = Array.from(params.entries())
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([k, v]) => `${k}=${v}`)
      .join('\n');
    const secret = crypto.createHmac('sha256', 'WebAppData').update(process.env.BOT_TOKEN).digest();
    const calc = crypto.createHmac('sha256', secret).update(checkStr).digest('hex');
    if (calc !== hash) return null;
    const u = params.get('user');
    return u ? JSON.parse(u) : null;
  } catch {
    return null;
  }
}

async function tgApi(method, payload) {
  if (!process.env.BOT_TOKEN) return null;
  const r = await fetch(`https://api.telegram.org/bot${process.env.BOT_TOKEN}/${method}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
  return r.json().catch(() => null);
}

async function reviewTaskProof(utId, step, approve) {
  const { data: ut } = await supabase
    .from('tg_user_tasks')
    .select('*, tg_tasks(title, step1_coins, step2_coins)')
    .eq('id', utId)
    .single();

  if (!ut) return { ok: false, msg: 'Task record not found.' };

  const title = ut.tg_tasks?.title || 'Task';
  const s1Coins = ut.tg_tasks?.step1_coins || 50;
  const s2Coins = ut.tg_tasks?.step2_coins || 100;

  if (step === 1 && ut.status === 'review_ss1') {
    if (approve) {
      const { data: u } = await supabase.from('tg_users').select('coins').eq('tg_id', ut.tg_id).single();
      await supabase.from('tg_users').update({ coins: (u?.coins || 0) + s1Coins }).eq('tg_id', ut.tg_id);
      await supabase.from('tg_user_tasks').update({
        status: 'cooldown_3h',
        step1_approved_at: new Date().toISOString()
      }).eq('id', utId);
      await tgApi('sendMessage', {
        chat_id: ut.tg_id,
        text: `Approved! Your proof for "${title}" was accepted (+${s1Coins} Coins).\nCome back in 3 hours to finish the 5-minute bonus for +${s2Coins} more Coins.`
      }).catch(() => {});
      return { ok: true, msg: `Approved (+${s1Coins} Coins)` };
    } else {
      await supabase.from('tg_user_tasks').update({ status: 'pending_ss1' }).eq('id', utId);
      await tgApi('sendMessage', {
        chat_id: ut.tg_id,
        text: `Your screenshot for "${title}" was rejected. Please submit a genuine screenshot again.`
      }).catch(() => {});
      return { ok: true, msg: 'Rejected (Step 1)' };
    }
  }

  if (step === 2 && ut.status === 'review_ss2') {
    if (approve) {
      const { data: u } = await supabase.from('tg_users').select('coins').eq('tg_id', ut.tg_id).single();
      await supabase.from('tg_users').update({ coins: (u?.coins || 0) + s2Coins }).eq('tg_id', ut.tg_id);
      await supabase.from('tg_user_tasks').update({ status: 'completed' }).eq('id', utId);
      await tgApi('sendMessage', {
        chat_id: ut.tg_id,
        text: `Awesome! Your 3-hour bonus for "${title}" was approved (+${s2Coins} Coins credited).`
      }).catch(() => {});
      return { ok: true, msg: `Approved (+${s2Coins} Coins)` };
    } else {
      await supabase.from('tg_user_tasks').update({ status: 'step2_ready' }).eq('id', utId);
      await tgApi('sendMessage', {
        chat_id: ut.tg_id,
        text: `Your Step 2 screenshot for "${title}" was rejected. Please upload a genuine screenshot again.`
      }).catch(() => {});
      return { ok: true, msg: 'Rejected (Step 2)' };
    }
  }

  return { ok: false, msg: 'Already processed.' };
}

async function reviewWithdrawal(wdId, approve) {
  const { data: wd } = await supabase.from('tg_withdrawals').select('*').eq('id', wdId).single();
  if (!wd || wd.status !== 'pending') return { ok: false, msg: 'Already processed.' };

  if (approve) {
    await supabase.from('tg_withdrawals').update({ status: 'paid' }).eq('id', wdId);
    await tgApi('sendMessage', {
      chat_id: wd.tg_id,
      text: `Payout Sent! Your Rs.${wd.amount_inr} (${wd.method}) withdrawal has been completed.`
    }).catch(() => {});
    return { ok: true, msg: 'Marked as Paid' };
  } else {
    const { data: u } = await supabase.from('tg_users').select('coins').eq('tg_id', wd.tg_id).single();
    await supabase.from('tg_users').update({ coins: (u?.coins || 0) + wd.coins }).eq('tg_id', wd.tg_id);
    await supabase.from('tg_withdrawals').update({ status: 'rejected' }).eq('id', wdId);
    await tgApi('sendMessage', {
      chat_id: wd.tg_id,
      text: `Your withdrawal was rejected and ${wd.coins} Coins have been refunded to your wallet.`
    }).catch(() => {});
    return { ok: true, msg: 'Rejected & Refunded' };
  }
}

module.exports = {
  supabase,
  STEP1_MS,
  COOLDOWN_MS,
  STEP2_MS,
  randTarget,
  makeQuiz,
  verifyInitData,
  tgApi,
  reviewTaskProof,
  reviewWithdrawal
};
