import { useEffect, useRef, useState } from 'react'
import { accountBridge, postBridge, type Post, type PostComment } from '../lib/bridge'
import { Avatar, useBridge } from './Home'

const GRADIENTS = [
  'from-rose-500 to-orange-400',
  'from-indigo-600 to-sky-400',
  'from-emerald-600 to-lime-400',
  'from-fuchsia-600 to-pink-400',
  'from-slate-800 to-slate-500',
]

export function timeAgo(t: number) {
  const s = Math.max(1, Math.round((Date.now() - t) / 1000))
  if (s < 60) return "à l'instant"
  if (s < 3600) return `il y a ${Math.round(s / 60)} min`
  if (s < 86400) return `il y a ${Math.round(s / 3600)} h`
  return `il y a ${Math.round(s / 86400)} j`
}

const authorName = (id: number) => accountBridge.user(id)?.name ?? 'Utilisateur'

function showError(error: unknown) {
  console.error('Posts module error:', error)
  window.alert(error instanceof Error ? error.message : 'Une erreur est survenue.')
}

/** Photo ou vidéo de la publication ; sans média, une carte colorée affiche la légende. */
function PostMedia({ post, active }: { post: Post; active: boolean }) {
  const ref = useRef<HTMLVideoElement>(null)

  useEffect(() => {
    const video = ref.current
    if (!video) return

    if (active) void video.play().catch(() => undefined)
    else video.pause()
  }, [active])

  if (post.mediaUrl && post.mediaType === 'image') {
    return (
      <img
        src={post.mediaUrl}
        alt=""
        className="absolute inset-0 w-full h-full object-contain bg-black"
      />
    )
  }

  if (post.mediaUrl) {
    return (
      <video
        ref={ref}
        src={post.mediaUrl}
        className="absolute inset-0 w-full h-full object-contain bg-black"
        loop
        muted
        playsInline
        controls={false}
      />
    )
  }

  return (
    <div className={`absolute inset-0 bg-gradient-to-br ${GRADIENTS[post.id % GRADIENTS.length]} flex items-center justify-center p-10`}>
      <p className="text-white/95 text-2xl md:text-3xl font-extrabold text-center leading-snug drop-shadow">
        {post.caption}
      </p>
    </div>
  )
}

/** Vignette d'une publication. */
export function PostMiniature({ post }: { post: Post }) {
  return (
    <div className={`aspect-[9/14] rounded-2xl overflow-hidden relative bg-gradient-to-br ${GRADIENTS[post.id % GRADIENTS.length]}`}>
      {post.mediaUrl && post.mediaType === 'image' && (
        <img src={post.mediaUrl} alt="" className="absolute inset-0 w-full h-full object-cover" />
      )}
      {post.mediaUrl && post.mediaType !== 'image' && (
        <video src={post.mediaUrl} className="absolute inset-0 w-full h-full object-cover" muted playsInline />
      )}
      <div className="absolute inset-x-0 bottom-0 p-2 bg-gradient-to-t from-black/60 to-transparent text-white text-xs">
        <p className="line-clamp-2 font-semibold">
          {post.caption || (post.mediaType === 'image' ? 'Photo' : 'Vidéo')}
        </p>
        <p className="opacity-80">❤️ {post.likes.length}</p>
      </div>
    </div>
  )
}

/** Fil de publications. */
export default function VideoFeed({ userId }: { userId: number }) {
  const [mineOnly, setMineOnly] = useState(false)
  const posts = useBridge(postBridge, () =>
    mineOnly ? postBridge.userPosts(userId) : postBridge.posts()
  )

  const [commentsFor, setCommentsFor] = useState<number | null>(null)
  const [publishing, setPublishing] = useState(false)
  const [activeId, setActiveId] = useState<number | null>(null)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const element = root.current
    if (!element) return

    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting && entry.intersectionRatio >= 0.6) {
            setActiveId(Number((entry.target as HTMLElement).dataset.post))
          }
        }
      },
      { root: element, threshold: [0.6] },
    )

    element.querySelectorAll('[data-post]').forEach((node) => observer.observe(node))
    return () => observer.disconnect()
  }, [posts.length, mineOnly])

  return (
    <div className="h-full relative bg-black">
      <div className="absolute top-0 inset-x-0 z-20 flex items-center justify-center gap-5 p-3 text-white bg-gradient-to-b from-black/50 to-transparent">
        <button
          className={`font-bold text-[15px] ${mineOnly ? 'opacity-60' : 'underline underline-offset-8'}`}
          onClick={() => setMineOnly(false)}
        >
          Pour vous
        </button>

        <button
          className={`font-bold text-[15px] ${mineOnly ? 'underline underline-offset-8' : 'opacity-60'}`}
          onClick={() => setMineOnly(true)}
        >
          Mes vidéos
        </button>

        <button
          className="absolute right-3 rounded-full bg-brand px-4 py-1.5 text-sm font-bold"
          onClick={() => setPublishing(true)}
        >
          + Publier
        </button>
      </div>

      <div ref={root} className="h-full overflow-y-scroll snap-y snap-mandatory">
        {posts.length === 0 && (
          <div className="h-full flex flex-col items-center justify-center gap-3 text-white/80">
            <p>
              {mineOnly
                ? "Vous n'avez rien publié pour l'instant."
                : 'Aucune publication pour le moment.'}
            </p>
            <button
              className="rounded-full bg-brand px-5 py-2 font-bold text-white"
              onClick={() => setPublishing(true)}
            >
              Publier
            </button>
          </div>
        )}

        {posts.map((post) => (
          <PostCard
            key={post.id}
            post={post}
            userId={userId}
            active={post.id === activeId}
            onComments={() => setCommentsFor(post.id)}
          />
        ))}
      </div>

      {commentsFor !== null && (
        <CommentsSheet
          postId={commentsFor}
          userId={userId}
          onClose={() => setCommentsFor(null)}
        />
      )}

      {publishing && (
        <PublishDialog
          onClose={() => setPublishing(false)}
          onDone={() => {
            setPublishing(false)
            setMineOnly(false)
            root.current?.scrollTo({ top: 0 })
          }}
        />
      )}
    </div>
  )
}

function PostCard({
  post,
  userId,
  active,
  onComments,
}: {
  post: Post
  userId: number
  active: boolean
  onComments: () => void
}) {
  const count = useBridge(postBridge, () =>
    postBridge.comments(post.id).filter((comment) => !comment.deleted).length
  )

  const [menu, setMenu] = useState(false)
  const liked = post.likes.includes(userId)
  const mine = post.authorId === userId

  function edit() {
    setMenu(false)
    const caption = window.prompt('Modifier la légende', post.caption)

    if (caption !== null) {
      void postBridge.editPost(post.id, caption).catch(showError)
    }
  }

  function remove() {
    setMenu(false)

    if (window.confirm('Supprimer cette publication ?')) {
      void postBridge.removePost(post.id).catch(showError)
    }
  }

  return (
    <section data-post={post.id} className="h-full snap-start snap-always relative overflow-hidden">
      <PostMedia post={post} active={active} />

      <div className="absolute inset-x-0 bottom-0 p-4 pr-20 pb-6 bg-gradient-to-t from-black/70 to-transparent text-white">
        <div className="flex items-center gap-2 mb-1.5">
          <Avatar name={authorName(post.authorId)} size={32} />
          <span className="font-bold">{authorName(post.authorId)}</span>
          <span className="text-xs opacity-70">{timeAgo(post.time)}</span>
        </div>

        {post.mediaUrl && post.caption && (
          <p className="text-sm">
            {post.caption}{post.edited ? ' (modifié)' : ''}
          </p>
        )}

        {!post.mediaUrl && post.edited && (
          <p className="text-xs opacity-70">modifié</p>
        )}
      </div>

      <div className="absolute right-3 bottom-24 flex flex-col items-center gap-5 text-white">
        <button
          className="flex flex-col items-center"
          onClick={() => void postBridge.toggleLike(post.id).catch(showError)}
          aria-label="J'aime"
        >
          <span className="text-3xl drop-shadow">{liked ? '❤️' : '🤍'}</span>
          <span className="text-xs font-bold">{post.likes.length}</span>
        </button>

        <button
          className="flex flex-col items-center"
          onClick={onComments}
          aria-label="Commentaires"
        >
          <span className="text-3xl drop-shadow">💬</span>
          <span className="text-xs font-bold">{count}</span>
        </button>

        {mine && (
          <div className="relative">
            <button
              className="text-3xl drop-shadow"
              onClick={() => setMenu(!menu)}
              aria-label="Plus"
            >
              ⋮
            </button>

            {menu && (
              <div className="absolute right-10 bottom-0 bg-white text-ink rounded-xl shadow-lg border border-hairline py-1 w-44 text-sm">
                <button
                  className="w-full text-left px-4 py-2 hover:bg-page"
                  onClick={edit}
                >
                  Modifier la légende
                </button>
                <button
                  className="w-full text-left px-4 py-2 hover:bg-page text-negative"
                  onClick={remove}
                >
                  Supprimer la publication
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </section>
  )
}

/** Commentaires et réponses d'une publication. */
function CommentsSheet({
  postId,
  userId,
  onClose,
}: {
  postId: number
  userId: number
  onClose: () => void
}) {
  const all = useBridge(postBridge, () => postBridge.comments(postId))
  const [text, setText] = useState('')
  const [replyTo, setReplyTo] = useState<PostComment | null>(null)
  const [editing, setEditing] = useState<PostComment | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    void postBridge.refreshComments(postId).catch((reason: unknown) => {
      console.error('Comments loading failed:', reason)
      setError('Impossible de charger les commentaires.')
    })
  }, [postId])

  const visible = all.filter(
    (comment) =>
      !comment.deleted ||
      all.some((reply) => reply.parentId === comment.id && !reply.deleted)
  )

  const roots = visible.filter((comment) => comment.parentId == null)

  async function submit() {
    const value = text.trim()
    if (!value || busy) return

    setBusy(true)
    setError('')

    try {
      if (editing) {
        await postBridge.editComment(editing.id, value)
      } else {
        await postBridge.addComment(
          postId,
          value,
          replyTo ? (replyTo.parentId ?? replyTo.id) : undefined
        )
      }

      setText('')
      setReplyTo(null)
      setEditing(null)
    } catch (reason) {
      console.error('Comment submission failed:', reason)
      setError('Impossible d’enregistrer le commentaire.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div
      className="absolute inset-0 z-30 flex items-end md:items-stretch md:justify-end bg-black/40"
      onClick={onClose}
    >
      <div
        className="bg-white w-full md:w-[420px] h-[75%] md:h-full rounded-t-3xl md:rounded-none flex flex-col"
        onClick={(event) => event.stopPropagation()}
      >
        <header className="flex items-center px-4 py-3 border-b border-hairline">
          <h3 className="font-bold flex-1">
            Commentaires ({all.filter((comment) => !comment.deleted).length})
          </h3>
          <button className="text-xl px-2" onClick={onClose} aria-label="Fermer">
            ✕
          </button>
        </header>

        <div className="flex-1 overflow-y-auto px-4 py-3 flex flex-col gap-4">
          {roots.length === 0 && (
            <p className="text-sm text-secondary">
              Aucun commentaire. Soyez le premier !
            </p>
          )}

          {roots.map((comment) => (
            <div key={comment.id} className="flex flex-col gap-3">
              <CommentRow
                c={comment}
                userId={userId}
                onReply={() => {
                  setReplyTo(comment)
                  setEditing(null)
                }}
                onEdit={() => {
                  setEditing(comment)
                  setReplyTo(null)
                  setText(comment.text)
                }}
              />

              {visible
                .filter((reply) => reply.parentId === comment.id)
                .map((reply) => (
                  <div key={reply.id} className="ml-10">
                    <CommentRow
                      c={reply}
                      userId={userId}
                      onReply={() => {
                        setReplyTo(reply)
                        setEditing(null)
                      }}
                      onEdit={() => {
                        setEditing(reply)
                        setReplyTo(null)
                        setText(reply.text)
                      }}
                    />
                  </div>
                ))}
            </div>
          ))}
        </div>

        <div className="border-t border-hairline p-3 flex flex-col gap-2">
          {(replyTo || editing) && (
            <div className="flex items-center text-xs text-secondary bg-page rounded-lg px-3 py-1.5">
              <span className="flex-1 truncate">
                {editing
                  ? 'Modification du commentaire'
                  : `Réponse à ${authorName(replyTo!.authorId)}`}
              </span>
              <button
                onClick={() => {
                  setReplyTo(null)
                  setEditing(null)
                  setText('')
                }}
              >
                Annuler
              </button>
            </div>
          )}

          {error && <p className="text-xs text-negative">{error}</p>}

          <div className="flex gap-2">
            <input
              className="flex-1 rounded-full bg-muted px-4 py-2.5 text-sm outline-none"
              placeholder="Ajouter un commentaire…"
              value={text}
              disabled={busy}
              onChange={(event) => setText(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') void submit()
              }}
            />

            <button
              className="rounded-full bg-brand text-white px-4 font-semibold disabled:opacity-50"
              disabled={!text.trim() || busy}
              onClick={() => void submit()}
            >
              {busy ? '...' : editing ? 'Enregistrer' : 'Envoyer'}
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}

function CommentRow({
  c,
  userId,
  onReply,
  onEdit,
}: {
  c: PostComment
  userId: number
  onReply: () => void
  onEdit: () => void
}) {
  const mine = c.authorId === userId
  const liked = c.likes.includes(userId)

  return (
    <div className="flex gap-2.5">
      <Avatar name={authorName(c.authorId)} size={32} />

      <div className="flex-1 min-w-0">
        <p className="text-[13px]">
          <b>{authorName(c.authorId)}</b>{' '}
          <span className="text-secondary">
            {timeAgo(c.time)}{c.edited ? ' · modifié' : ''}
          </span>
        </p>

        {c.deleted ? (
          <p className="text-sm italic text-secondary">Commentaire supprimé</p>
        ) : (
          <>
            <p className="text-sm break-words">{c.text}</p>

            <div className="flex gap-4 text-xs text-secondary mt-1">
              <button
                onClick={() =>
                  void postBridge.toggleCommentLike(c.id).catch(showError)
                }
              >
                {liked ? '❤️' : '🤍'} {c.likes.length}
              </button>

              <button onClick={onReply}>Répondre</button>

              {mine && <button onClick={onEdit}>Modifier</button>}

              {mine && (
                <button
                  className="text-negative"
                  onClick={() => {
                    if (window.confirm('Supprimer ce commentaire ?')) {
                      void postBridge.removeComment(c.id).catch(showError)
                    }
                  }}
                >
                  Supprimer
                </button>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  )
}

/** Publication textuelle ; les médias seront activés avec l'intégration officielle de l'upload. */
function PublishDialog({
  onClose,
  onDone,
}: {
  onClose: () => void
  onDone: () => void
}) {
  const [caption, setCaption] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function publish() {
    const value = caption.trim()
    if (!value || busy) return

    setBusy(true)
    setError('')

    try {
      await postBridge.publish({ caption: value })
      onDone()
    } catch (reason) {
      console.error('Post publication failed:', reason)
      setError('Impossible de publier. Veuillez réessayer.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div
      className="absolute inset-0 z-40 flex items-center justify-center bg-black/60 p-4"
      onClick={onClose}
    >
      <div
        className="bg-white rounded-3xl w-full max-w-md p-6 flex flex-col gap-4"
        onClick={(event) => event.stopPropagation()}
      >
        <h3 className="text-xl font-extrabold">Publier</h3>

        <div className="rounded-2xl border-2 border-dashed border-hairline aspect-video flex items-center justify-center text-secondary text-sm bg-page p-6 text-center">
          La publication de photos et vidéos sera disponible après l’intégration officielle de l’upload.
        </div>

        <textarea
          className="w-full rounded-xl border border-hairline px-4 py-3 text-sm outline-none focus:border-brand"
          rows={3}
          placeholder="Que souhaitez-vous partager ?"
          value={caption}
          disabled={busy}
          onChange={(event) => setCaption(event.target.value)}
        />

        {error && <p className="text-sm text-negative">{error}</p>}

        <div className="flex gap-3 justify-end">
          <button
            className="rounded-xl px-4 py-2.5 font-semibold text-secondary"
            onClick={onClose}
            disabled={busy}
          >
            Annuler
          </button>

          <button
            className="rounded-xl bg-brand hover:bg-brand-dark text-white px-5 py-2.5 font-semibold disabled:opacity-50"
            disabled={!caption.trim() || busy}
            onClick={() => void publish()}
          >
            {busy ? 'Publication...' : 'Publier'}
          </button>
        </div>
      </div>
    </div>
  )
}