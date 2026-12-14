import { Component, type ErrorInfo, type ReactNode } from 'react'

const text = {
  title: 'Нещо се обърка на тази страница',
  body: 'Вашите предадени решения са запазени. Презаредете страницата или се върнете към заданията.',
  reload: 'Презареди',
  home: 'Към заданията',
}

interface State {
  failed: boolean
}

/**
 * Catches rendering errors so one broken screen does not blank the whole application.
 * Diagnostic details go to the console only; the user never sees stack traces or data.
 */
export class ErrorBoundary extends Component<{ children: ReactNode }, State> {
  state: State = { failed: false }

  static getDerivedStateFromError(): State {
    return { failed: true }
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('UI error', error.name, info.componentStack?.split('\n').slice(0, 3).join(' '))
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <main className="content-panel" role="alert">
        <h1>{text.title}</h1>
        <p>{text.body}</p>
        <p>
          <button type="button" onClick={() => window.location.reload()}>
            {text.reload}
          </button>{' '}
          <a href="/assignments">{text.home}</a>
        </p>
      </main>
    )
  }
}
