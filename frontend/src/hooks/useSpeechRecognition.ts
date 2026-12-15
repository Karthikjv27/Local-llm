import { useCallback, useEffect, useRef, useState } from 'react'

function recognitionConstructor(): SpeechRecognitionConstructor | null {
  if (typeof window === 'undefined') {
    return null
  }
  return window.SpeechRecognition ?? window.webkitSpeechRecognition ?? null
}

/**
 * Browser dictation. Audio stays in the browser's speech engine; nothing is sent to the backend.
 * `supported` is false on browsers without the API (for example Firefox), so callers can hide it.
 */
export function useSpeechRecognition(onTranscript: (text: string) => void) {
  const [listening, setListening] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const recognitionRef = useRef<SpeechRecognition | null>(null)
  const supported = recognitionConstructor() !== null

  const stop = useCallback(() => {
    recognitionRef.current?.stop()
    recognitionRef.current = null
    setListening(false)
  }, [])

  const start = useCallback(() => {
    const Constructor = recognitionConstructor()
    if (!Constructor) {
      return
    }
    const recognition = new Constructor()
    recognition.continuous = true
    recognition.interimResults = false
    recognition.lang = navigator.language || 'en-US'
    recognition.onresult = (event) => {
      let spoken = ''
      for (let index = event.resultIndex; index < event.results.length; index += 1) {
        const result = event.results[index]
        if (result.isFinal) {
          spoken += result[0].transcript
        }
      }
      const cleaned = spoken.trim()
      if (cleaned) {
        onTranscript(cleaned)
      }
    }
    recognition.onerror = (event) => {
      setError(event.error === 'not-allowed' ? 'Microphone access was denied.' : 'Voice input failed.')
      setListening(false)
    }
    recognition.onend = () => {
      recognitionRef.current = null
      setListening(false)
    }
    try {
      recognition.start()
      recognitionRef.current = recognition
      setError(null)
      setListening(true)
    } catch {
      setError('Voice input could not start.')
    }
  }, [onTranscript])

  const toggle = useCallback(() => {
    if (listening) {
      stop()
    } else {
      start()
    }
  }, [listening, start, stop])

  useEffect(() => () => recognitionRef.current?.abort(), [])

  return { supported, listening, error, toggle }
}
