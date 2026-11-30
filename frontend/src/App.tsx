import { RouterProvider } from 'react-router-dom'
import router from './router'
import ErrorBoundary from './components/ErrorBoundary'
import ToastContainer from './components/Toast'

function App() {
    return (
        <ErrorBoundary>
            <RouterProvider router={router} />
            <ToastContainer />
        </ErrorBoundary>
    )
}

export default App