const { supabase, tgApi, reviewTaskProof, reviewWithdrawal } = require('./_lib');

module.exports = async (req, res) => {
  if (req.method !== 'POST') return res.status(200).send('Hanura Bot Webhook Active');

  try {
    const update = req.body || {};
    const appUrl = process.env.APP_URL || `https://${req.headers.host}`;

    if (update.message && update.message.text) {
      const msg = update.message;
      const text = msg.text.trim();
      const chatId = msg.chat.id;
      const isAdmin = String(msg.from.id) === String(process.env.ADMIN_ID);

      if (/^\/start/.test(text)) {
        await tgApi('sendMessage', {
          chat_id: chatId,
          text: 'Welcome to Hanura Arena!\n\nSolve quick quizzes, collect gems, unlock partner tasks, and earn coins for Google Play codes & UPI rewards.',
          reply_markup: {
            inline_keyboard: [[{ text: 'Play Hanura & Earn', web_app: { url: appUrl } }]]
          }
        });
      } else if (isAdmin && text === '/stats') {
        const [uRes, pRes, wRes] = await Promise.all([
          supabase.from('tg_users').select('coins'),
          supabase.from('tg_user_tasks').select('id').in('status', ['review_ss1', 'review_ss2']),
          supabase.from('tg_withdrawals').select('id').eq('status', 'pending')
        ]);
        const users = uRes.data || [];
        const coins = users.reduce((s, u) => s + (u.coins || 0), 0);
        await tgApi('sendMessage', {
          chat_id: chatId,
          text: `Hanura Stats\nUsers: ${users.length}\nTotal Coins: ${coins}\nPending Proofs: ${(pRes.data || []).length}\nPending Withdrawals: ${(wRes.data || []).length}`
        });
      }
    }

    if (update.callback_query) {
      const q = update.callback_query;
      if (String(q.from.id) !== String(process.env.ADMIN_ID)) {
        await tgApi('answerCallbackQuery', { callback_query_id: q.id, text: 'Admin only' });
        return res.status(200).json({ ok: true });
      }
      const [act, id] = (q.data || '').split(':');
      let result = { ok: false, msg: 'Unknown action' };

      if (act === 'app1') result = await reviewTaskProof(id, 1, true);
      else if (act === 'rej1') result = await reviewTaskProof(id, 1, false);
      else if (act === 'app2') result = await reviewTaskProof(id, 2, true);
      else if (act === 'rej2') result = await reviewTaskProof(id, 2, false);
      else if (act === 'wdpay') result = await reviewWithdrawal(id, true);
      else if (act === 'wdrej') result = await reviewWithdrawal(id, false);

      await tgApi('answerCallbackQuery', { callback_query_id: q.id, text: result.msg });
      if (result.ok && q.message) {
        const isPhoto = !!q.message.photo;
        if (isPhoto) {
          await tgApi('editMessageCaption', {
            chat_id: q.message.chat.id,
            message_id: q.message.message_id,
            caption: `${result.msg}\n${q.message.caption || ''}`
          });
        } else {
          await tgApi('editMessageText', {
            chat_id: q.message.chat.id,
            message_id: q.message.message_id,
            text: `${result.msg}\n\n${q.message.text || ''}`
          });
        }
      }
    }
  } catch (e) {
    console.error('Webhook error:', e);
  }

  return res.status(200).json({ ok: true });
};
