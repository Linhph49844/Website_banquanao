// Toast notification utility
const Toast = {
    success: function(message, title, options) {
        this._show('success', message, title, options);
    },
    error: function(message, title, options) {
        this._show('error', message, title, options);
    },
    warning: function(message, title, options) {
        this._show('warning', message, title, options);
    },
    info: function(message, title, options) {
        this._show('info', message, title, options);
    },
    _show: function(type, message, title, options) {
        // Simple console fallback if toast container doesn't exist
        console.log(`[${type.toUpperCase()}] ${title || ''}: ${message}`);
        
        // Try to find or create toast container
        let container = document.getElementById('toast-container');
        if (!container) {
            container = document.createElement('div');
            container.id = 'toast-container';
            container.style.cssText = 'position: fixed; top: 20px; right: 20px; z-index: 9999;';
            document.body.appendChild(container);
        }
        
        // Create toast element
        const toast = document.createElement('div');
        toast.className = `alert alert-${type === 'error' ? 'danger' : type} alert-dismissible fade show`;
        toast.style.cssText = 'min-width: 300px; margin-bottom: 10px;';
        toast.innerHTML = `
            ${title ? `<strong>${title}</strong><br>` : ''}
            ${message}
            <button type="button" class="btn-close" data-bs-dismiss="alert"></button>
        `;
        
        container.appendChild(toast);
        
        // Auto remove after 3 seconds
        setTimeout(() => {
            if (toast.parentNode) {
                toast.remove();
            }
        }, options?.duration || 3000);
    }
};

