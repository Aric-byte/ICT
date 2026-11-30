import { Component, type ErrorInfo, type ReactNode } from 'react'

interface ErrorBoundaryProps {
    children: ReactNode
    fallback?: (error: Error, reset: () => void) => ReactNode
}

interface ErrorBoundaryState {
    error: Error | null
}

export default class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
    state: ErrorBoundaryState = { error: null }

    static getDerivedStateFromError(error: Error): ErrorBoundaryState {
        return { error }
    }

    componentDidCatch(error: Error, info: ErrorInfo) {
        console.error('[ErrorBoundary]', error, info)
    }

    reset = () => {
        this.setState({ error: null })
    }

    render(): ReactNode {
        const { error } = this.state
        if (!error) return this.props.children
        if (this.props.fallback) return this.props.fallback(error, this.reset)
        return (
            <div className="error-boundary" role="alert">
                <div className="error-boundary-icon">⚠</div>
                <h2 className="error-boundary-title">页面渲染异常</h2>
                <p className="error-boundary-message">{error.message || '未知错误'}</p>
                <button className="error-boundary-btn" onClick={this.reset}>
                    尝试恢复
                </button>
                <button
                    className="error-boundary-btn error-boundary-btn-secondary"
                    onClick={() => window.location.reload()}
                >
                    刷新页面
                </button>
            </div>
        )
    }
}