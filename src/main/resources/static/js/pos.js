(() => {
    const init = () => {
        const currency = new Intl.NumberFormat('en-US'); // Sử dụng en-US để có dấu phẩy (,) thay vì dấu chấm (.)
        // Thứ tự ưu tiên hiển thị size (các size phổ biến) - không giới hạn các size có thể hiển thị
        const SIZE_PRIORITY = ['XS', 'S', 'M', 'L', 'XL', 'XXL', '2XL', '3XL', '4XL', 'Freesize'];

        // ===== ANTI-SPAM UTILITIES =====
        const antiSpam = {
            lastClickTime: {},
            clickCounts: {},
            processing: {},
            spamNotified: {}, // Track đã hiện thông báo spam chưa
            toastNotified: {}, // Track đã hiện Toast notification chưa

            // Throttle: Giới hạn số lần gọi hàm trong khoảng thời gian
            canExecute(key, delay = 300) {
                const now = Date.now();
                const lastTime = this.lastClickTime[key] || 0;

                if (now - lastTime >= delay) {
                    this.lastClickTime[key] = now;
                    return true;
                } else {
                    // Chỉ hiện thông báo nếu chưa hiện trong vòng 2 giây
                    if (!this.spamNotified[key] || now - this.spamNotified[key] > 2000) {
                        SafeToast.warning('Bạn đang thao tác quá nhanh!', 'Vui lòng chờ');
                        this.spamNotified[key] = now;
                    }
                    return false;
                }
            },

            // Detect spam: Phát hiện click liên tục
            detectSpam(key, maxClicks = 5, timeWindow = 2000) {
                const now = Date.now();

                if (!this.clickCounts[key]) {
                    this.clickCounts[key] = [];
                }

                // Lọc bỏ các click cũ ngoài time window
                this.clickCounts[key] = this.clickCounts[key].filter(time => now - time < timeWindow);

                // Thêm click mới
                this.clickCounts[key].push(now);

                // Kiểm tra spam
                if (this.clickCounts[key].length > maxClicks) {
                    // CHỈ HIỆN THÔNG BÁO 1 LẦN trong mỗi phiên spam (3 giây)
                    if (!this.spamNotified[key] || now - this.spamNotified[key] > 3000) {
                        SafeToast.error('Bạn đang spam! Vui lòng đợi một chút.', 'Thao tác quá nhanh');
                        this.spamNotified[key] = now;
                    }
                    return true; // Là spam
                }

                return false; // Không spam
            },

            // Reset counter cho một key
            reset(key) {
                delete this.lastClickTime[key];
                delete this.clickCounts[key];
                delete this.processing[key];
                delete this.spamNotified[key];
            }
        };

        // ===== SAFE TOAST WRAPPER - Chống spam notification =====
        const SafeToast = {
            // Tạo key duy nhất cho mỗi thông báo dựa trên type + message
            _getKey(type, message, title) {
                return `${type}-${message}-${title || ''}`;
            },

            // Kiểm tra có nên hiện thông báo không (chống spam)
            _shouldShow(type, message, title) {
                const key = this._getKey(type, message, title);
                const now = Date.now();
                const lastTime = antiSpam.toastNotified[key] || 0;
                const cooldown = 2000; // 2 giây cooldown cho mỗi loại thông báo

                if (now - lastTime >= cooldown) {
                    antiSpam.toastNotified[key] = now;
                    return true;
                }
                return false;
            },

            warning(message, title, options) {
                if (this._shouldShow('warning', message, title)) {
                    Toast.warning(message, title, options);
                }
            },

            error(message, title, options) {
                if (this._shouldShow('error', message, title)) {
                    Toast.error(message, title, options);
                }
            },

            success(message, title, options) {
                if (this._shouldShow('success', message, title)) {
                    Toast.success(message, title, options);
                }
            },

            info(message, title, options) {
                if (this._shouldShow('info', message, title)) {
                    Toast.info(message, title, options);
                }
            }
        };

        const state = {
            cart: [],
            products: [],
            groupedProducts: [],
            filteredGroupedProducts: [],
            productCache: new Map(),
            promotionCache: new Map(),  // Cache promotion info cho product detail
            groupLookup: new Map(),
            brands: new Set(),
            selectedCustomer: null,
            vouchers: [],
            selectedVoucher: null,
            voucherDiscount: 0,
            shippingFee: 0,
            lastSubTotal: null,        // Lưu tổng tiền lần trước để so sánh khi reload voucher
            pendingInvoices: [],      // Danh sách hóa đơn trong queue chờ (draft + completed)
            invoiceDrafts: [],         // Danh sách hóa đơn đang làm việc (tabs)
            lastInvoice: null,
            lastPayload: null,
            invoiceCounter: 0,         // Counter cho hóa đơn thường
            pendingSequence: 0,        // Counter cho hóa đơn chờ (completed)
            activeInvoiceId: null,
            activeInvoiceLabel: '',
            editingInvoiceId: null,    // ID hóa đơn đang chỉnh sửa (nếu có)
            editingInvoiceCode: null,  // Mã hóa đơn đang chỉnh sửa
            pendingSelectedIndex: null,
            shouldPrintInvoice: false  // Lưu trạng thái checkbox in hóa đơn
        };

        // ===== AUTO-SAVE TO LOCALSTORAGE =====
        const AUTO_SAVE_KEY = 'pos_auto_save_data';
        const AUTO_SAVE_DEBOUNCE_MS = 1000; // Lưu sau 1 giây không có thay đổi
        let autoSaveTimer = null;

        // Hàm lưu state vào LocalStorage
        function saveToLocalStorage() {
            try {
                const dataToSave = {
                    version: '1.0',
                    timestamp: new Date().toISOString(),
                    invoiceDrafts: state.invoiceDrafts.map(draft => ({
                        ...draft,
                        // Convert Date objects to ISO strings for JSON serialization
                        createdAt: draft.createdAt instanceof Date ? draft.createdAt.toISOString() : draft.createdAt
                    })),
                    activeInvoiceId: state.activeInvoiceId,
                    activeInvoiceLabel: state.activeInvoiceLabel,
                    invoiceCounter: state.invoiceCounter,
                    pendingSequence: state.pendingSequence,
                    pendingInvoices: state.pendingInvoices
                };
                localStorage.setItem(AUTO_SAVE_KEY, JSON.stringify(dataToSave));
                console.log('💾 Auto-saved POS data to LocalStorage');
            } catch (error) {
                console.error('❌ Failed to save to LocalStorage:', error);
            }
        }

        // Hàm load state từ LocalStorage
        // CHỈ restore hóa đơn chờ (pending) do người dùng chủ động lưu
        // KHÔNG restore invoice drafts - chúng đã bị xóa khi rời trang
        function loadFromLocalStorage() {
            try {
                const savedData = localStorage.getItem(AUTO_SAVE_KEY);
                if (!savedData) {
                    console.log('ℹ️ No saved POS data found');
                    return false;
                }

                const data = JSON.parse(savedData);
                if (!data || !data.version) {
                    console.log('ℹ️ Invalid saved data format');
                    return false;
                }

                // KHÔNG restore invoiceDrafts - chỉ hóa đơn được thanh toán thành công
                // hoặc người dùng chủ động lưu vào "hóa đơn chờ" mới được giữ lại
                state.invoiceDrafts = [];
                state.activeInvoiceId = null;
                state.activeInvoiceLabel = '';

                state.invoiceCounter = data.invoiceCounter || 0;
                state.pendingSequence = data.pendingSequence || 0;

                // Chỉ restore pending invoices loại draft (hóa đơn chờ do người dùng chủ động lưu)
                // Không restore completed vì chúng đã bị xóa khi rời trang
                const pendingDrafts = (data.pendingInvoices || []).filter(entry => entry.type === 'draft');
                state.pendingInvoices = pendingDrafts;

                console.log(`✅ Restored ${state.pendingInvoices.length} pending invoices from LocalStorage`);
                return state.pendingInvoices.length > 0;
            } catch (error) {
                console.error('❌ Failed to load from LocalStorage:', error);
                return false;
            }
        }

        // Hàm xóa dữ liệu lưu trữ
        function clearLocalStorage() {
            try {
                localStorage.removeItem(AUTO_SAVE_KEY);
                console.log('🗑️ Cleared saved POS data from LocalStorage');
            } catch (error) {
                console.error('❌ Failed to clear LocalStorage:', error);
            }
        }

        // Hàm debounce auto-save (chỉ lưu sau 1s không có thay đổi)
        function triggerAutoSave() {
            if (autoSaveTimer) {
                clearTimeout(autoSaveTimer);
            }
            autoSaveTimer = setTimeout(() => {
                // Chỉ lưu nếu có hóa đơn đang làm việc
                if (state.invoiceDrafts.length > 0 || state.activeInvoiceId) {
                    saveToLocalStorage();
                }
            }, AUTO_SAVE_DEBOUNCE_MS);
        }

        // Kiểm tra có dữ liệu cần lưu không (có hóa đơn đang làm dở)
        function hasUnsavedWork() {
            return state.invoiceDrafts.length > 0 && state.invoiceDrafts.some(draft =>
                draft.cart && draft.cart.length > 0
            );
        }

        const root = document.querySelector('.pos-shell');
        if (!root) {
            return;
        }
        const defaultShipFee = Number(root.dataset.defaultShip || 0) || 0;

        const DOM = {
            startPanel: document.getElementById('startPanel'),
            workspace: document.getElementById('workspace'),
            btnStartOrder: document.getElementById('btnStartOrder'),
            invoiceTabBar: document.getElementById('invoiceTabBar'),
            productList: document.getElementById('productList'),
            emptyState: document.getElementById('emptyState'),
            search: document.getElementById('search'),
            brandFilter: document.getElementById('brandFilter'),
            btnSearch: document.getElementById('btnSearch'),
            btnReload: document.getElementById('btnReload'),
            btnChooseProduct: document.getElementById('btnChooseProduct'),
            cartBody: document.getElementById('cartBody'),
            btnClearCart: document.getElementById('btnClearCart'),
            subTotal: document.getElementById('subTotal'),
            voucherSelect: document.getElementById('voucherSelect'),
            voucherHelper: document.getElementById('voucherHelper'),
            voucherDiscount: document.getElementById('voucherDiscount'),

            cashPaymentSection: document.getElementById('cashPaymentSection'),
            amountReceived: document.getElementById('amountReceived'),
            grandTotal: document.getElementById('grandTotal'),
            changeAmount: document.getElementById('changeAmount'),
            customerSearch: document.getElementById('customerSearch'),
            btnFindCustomer: document.getElementById('btnFindCustomer'),
            customerResultBody: document.getElementById('customerResultBody'),
            selectedCustomerInfo: document.getElementById('selectedCustomerInfo'),
            selectedCustomerId: document.getElementById('selectedCustomerId'),
            customerExisting: document.getElementById('customerExisting'),
            customerNew: document.getElementById('customerNew'),
            existingCustomerBox: document.getElementById('existingCustomerBox'),
            newCustomerBox: document.getElementById('newCustomerBox'),
            customerName: document.getElementById('customerName'),
            customerPhone: document.getElementById('customerPhone'),
            customerEmail: document.getElementById('customerEmail'),
            customerStreet: document.getElementById('customerStreet'),
            customerProvince: document.getElementById('customerProvince'),
            customerDistrict: document.getElementById('customerDistrict'),
            customerWard: document.getElementById('customerWard'),
            customerAddress: document.getElementById('customerAddress'),
            paymentCash: document.getElementById('pmCash'),
            paymentBank: document.getElementById('pmBank'),
            bankNotice: document.getElementById('bankNotice'),
            orderNote: document.getElementById('orderNote'),
            btnOpenPaymentModal: document.getElementById('btnOpenPaymentModal'),
            btnConfirmPayment: document.getElementById('btnConfirmPayment'),
            paymentModal: document.getElementById('paymentModal'),
            paymentModalSubtotal: document.getElementById('paymentModalSubtotal'),
            paymentModalDiscount: document.getElementById('paymentModalDiscount'),
            // paymentModalShipping: document.getElementById('paymentModalShipping'), // Đã xóa element
            paymentModalGrandTotal: document.getElementById('paymentModalGrandTotal'),
            paymentConfirmationStatus: document.getElementById('paymentConfirmationStatus'),
            btnNewInvoice: document.getElementById('btnNewInvoice'),
            btnHoldInvoice: document.getElementById('btnHoldInvoice'),
            btnViewPending: document.getElementById('btnViewPending'),
            btnDeleteInvoice: document.getElementById('btnDeleteInvoice'),
            printInvoiceCheckbox: document.getElementById('printInvoiceCheckbox'), // Checkbox in hóa đơn trong payment modal
            bankQrWrapper: document.getElementById('bankQrWrapper'),
            bankQrImage: document.getElementById('bankQrImage'),
            bankQrLink: document.getElementById('bankQrLink'),
            receipt: document.getElementById('receipt'),
            rcptCode: document.getElementById('rcptCode'),
            rcptTime: document.getElementById('rcptTime'),
            rcptCustomer: document.getElementById('rcptCustomer'),
            rcptPhoneRow: document.getElementById('rcptPhoneRow'),
            rcptPhone: document.getElementById('rcptPhone'),
            rcptBody: document.getElementById('rcptBody'),
            rcptSubtotal: document.getElementById('rcptSubtotal'),
            rcptVoucherValueRow: document.getElementById('rcptVoucherValueRow'),
            rcptVoucherValue: document.getElementById('rcptVoucherValue'),
            rcptVoucher: document.getElementById('rcptVoucher'),
            rcptShip: document.getElementById('rcptShip'),
            rcptTotal: document.getElementById('rcptTotal'),
            rcptPaymentMethodRow: document.getElementById('rcptPaymentMethodRow'),
            rcptPaymentMethod: document.getElementById('rcptPaymentMethod'),
            rcptCashRow: document.getElementById('rcptCashRow'),
            rcptCashAmount: document.getElementById('rcptCashAmount'),
            rcptBankRow: document.getElementById('rcptBankRow'),
            rcptBankAmount: document.getElementById('rcptBankAmount'),
            rcptReceived: document.getElementById('rcptReceived'),
            rcptChange: document.getElementById('rcptChange'),
            pendingInvoiceBody: document.getElementById('pendingInvoiceBody'),
            pendingDetailPanel: document.getElementById('pendingDetailPanel'),
            pendingDetailContent: document.getElementById('pendingDetailContent'),
            pendingDetailActions: document.getElementById('pendingDetailActions'),
            pendingDetailPlaceholder: document.getElementById('pendingDetailPlaceholder')
        };

        const safeAddEvent = (element, event, handler) => {
            if (element && typeof element.addEventListener === 'function') {
                element.addEventListener(event, handler);
            }
        };

        // ===== KEYBOARD SHORTCUTS =====
        const keyboardShortcuts = {
            'F2': () => { // F2: Tạo hóa đơn mới
                if (DOM.workspace.style.display !== 'none') {
                    createNewInvoiceSession();
                }
            },
            'F3': () => { // F3: Focus vào ô tìm kiếm sản phẩm
                if (DOM.search) {
                    DOM.search.focus();
                    DOM.search.select();
                }
            },
            'F4': () => { // F4: Mở modal chọn sản phẩm
                if (DOM.btnChooseProduct) DOM.btnChooseProduct.click();
            },
            'F8': () => { // F8: Mở modal thanh toán
                if (DOM.btnOpenPaymentModal && state.cart.length > 0) {
                    DOM.btnOpenPaymentModal.click();
                }
            },
            'F9': () => { // F9: Xác nhận thanh toán
                if (DOM.btnConfirmPayment) DOM.btnConfirmPayment.click();
            },
            'F10': () => { // F10: Xem hóa đơn chờ
                if (DOM.btnViewPending) DOM.btnViewPending.click();
            },
            'Escape': () => { // ESC: Đóng modal đang mở
                document.querySelectorAll('.modal.show').forEach(modal => {
                    const bsModal = bootstrap?.Modal?.getInstance(modal);
                    if (bsModal) bsModal.hide();
                });
            }
        };

        document.addEventListener('keydown', (e) => {
            // Không kích hoạt shortcut khi đang nhập liệu
            const isTyping = ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName);

            if (keyboardShortcuts[e.key] && !isTyping) {
                e.preventDefault();
                keyboardShortcuts[e.key]();
            }
        });

        function createModalController(elementId) {
            const element = document.getElementById(elementId);
            if (!element) {
                return { show: () => {}, hide: () => {}, element: null };
            }
            const BootstrapModal = window.bootstrap?.Modal;
            if (BootstrapModal) {
                const instance = typeof BootstrapModal.getOrCreateInstance === 'function'
                    ? BootstrapModal.getOrCreateInstance(element)
                    : new BootstrapModal(element);
                return {
                    element,
                    show: () => instance.show(),
                    hide: () => instance.hide()
                };
            }
            return {
                element,
                show: () => {
                    element.classList.add('show');
                    element.style.display = 'block';
                    element.removeAttribute('aria-hidden');
                    document.body.classList.add('modal-open');
                    document.body.style.overflow = 'hidden';
                },
                hide: () => {
                    element.classList.remove('show');
                    element.style.display = 'none';
                    element.setAttribute('aria-hidden', 'true');
                    document.body.classList.remove('modal-open');
                    document.body.style.removeProperty('overflow');
                }
            };
        }

        const modals = {
            product: createModalController('productChooserModal'),
            pending: createModalController('pendingInvoiceModal')
        };

        // Reset pending detail khi đóng modal
        if (modals.pending.element) {
            modals.pending.element.addEventListener('hidden.bs.modal', () => {
                console.log('Pending modal closed - resetting detail');
                console.log('Pending invoices after close:', state.pendingInvoices.length);
                state.pendingInvoices.forEach((entry, idx) => {
                    console.log(`  [${idx}] type=${entry.type}, label=${entry.type === 'draft' ? entry.draft.label : entry.pendingLabel}`);
                });
                resetPendingDetail();
            });
        }

        const modalProductBody = document.getElementById('modalProductBody');
        const modalProductName = document.getElementById('modalProductName');
        const modalBrandName = document.getElementById('modalBrandName');

        function fmt(value) {
            return currency.format(Number(value || 0)) + ' đ';
        }

        function normalizeSizeLabel(value) {
            const label = (value ?? '').toString().trim();
            return label.length ? label : 'Freesize';
        }

        // Hàm update tabs - Hiển thị hóa đơn đang làm việc
        function updateInvoiceTabs() {
            if (!DOM.invoiceTabBar) return;

            // Loại bỏ các draft lỗi (completed invoice không được ở trong drafts)
            state.invoiceDrafts = state.invoiceDrafts.filter(draft =>
                !(draft.id && draft.id.startsWith('completed-'))
            );

            const isViewingCompleted = state.activeInvoiceId && state.activeInvoiceId.startsWith('completed-');

            if (!state.invoiceDrafts.length && !isViewingCompleted) {
                DOM.invoiceTabBar.innerHTML = '<span class="badge bg-primary-subtle text-primary fw-semibold px-3 py-2">Chưa có hóa đơn</span>';
                return;
            }

            // Tách hóa đơn thường và hóa đơn chờ (trong drafts)
            const normalDrafts = state.invoiceDrafts.filter(draft => !draft.label.includes('chờ'));
            const pendingDrafts = state.invoiceDrafts.filter(draft => draft.label.includes('chờ'));

            let html = '';

            // Dòng 1: Hóa đơn thường
            if (normalDrafts.length > 0) {
                html += '<div class="invoice-tabs-row">';
                html += normalDrafts.map(draft => {
                    const active = draft.id === state.activeInvoiceId;
                    const isEditing = draft.editingInvoiceId != null;
                    const classes = active ? 'invoice-tab active' : 'invoice-tab';
                    const editingClass = isEditing ? ' editing-tab' : '';
                    const label = draft.label || 'Hóa đơn';
                    const icon = isEditing ? '<i class="bi bi-pencil-square me-1"></i>' : '';
                    return `
                        <button type="button" class="${classes}${editingClass}" data-invoice-tab="${draft.id}" ${isEditing ? 'data-editing="true"' : ''}>
                            ${icon}${label}
                            <span class="tab-close" data-close-tab="${draft.id}" title="Đóng">×</span>
                        </button>
                    `;
                }).join('');
                html += '</div>';
            }

            // Dòng 2: Completed invoice (nếu đang xem từ queue)
            if (isViewingCompleted) {
                html += '<div class="invoice-tabs-row invoice-tabs-pending">';
                const label = state.activeInvoiceLabel || 'Hóa đơn chờ';
                html += `
                    <button type="button" class="invoice-tab active" data-invoice-tab="${state.activeInvoiceId}">
                        ${label}
                        <span class="tab-close" data-close-completed="${state.activeInvoiceId}" title="Đóng">×</span>
                    </button>
                `;
                html += '</div>';
            }

            // Dòng 3: Hóa đơn chờ trong drafts (không nên có, nhưng để backup)
            if (pendingDrafts.length > 0) {
                html += '<div class="invoice-tabs-row invoice-tabs-pending">';
                html += pendingDrafts.map(draft => {
                    const active = draft.id === state.activeInvoiceId;
                    const classes = active ? 'invoice-tab active' : 'invoice-tab';
                    const label = draft.label || 'Hóa đơn';
                    return `
                        <button type="button" class="${classes}" data-invoice-tab="${draft.id}">
                            ${label}
                            <span class="tab-close" data-close-tab="${draft.id}" title="Đóng">×</span>
                        </button>
                    `;
                }).join('');
                html += '</div>';
            }

            DOM.invoiceTabBar.innerHTML = html;

            // Event: Click vào tab
            DOM.invoiceTabBar.querySelectorAll('[data-invoice-tab]').forEach(btn => {
                btn.addEventListener('click', async (e) => {
                    if (e.target.classList.contains('tab-close')) return;

                    const targetId = btn.dataset.invoiceTab;
                    if (!targetId || targetId === state.activeInvoiceId) return;

                    console.log('Switching tab from', state.activeInvoiceId, 'to', targetId);
                    console.log('Pending invoices before switch:', state.pendingInvoices.length);

                    upsertActiveDraftFromForm();
                    const targetDraft = state.invoiceDrafts.find(item => item.id === targetId);
                    if (targetDraft) {
                        await restoreDraft(targetDraft);
                    }

                    console.log('Pending invoices after switch:', state.pendingInvoices.length);
                });
            });

            // Event: Đóng tab thường
            DOM.invoiceTabBar.querySelectorAll('[data-close-tab]').forEach(closeBtn => {
                closeBtn.addEventListener('click', async (e) => {
                    e.stopPropagation();
                    const tabId = closeBtn.dataset.closeTab;
                    if (!tabId) return;

                    const draft = state.invoiceDrafts.find(item => item.id === tabId);
                    const hasItems = draft && draft.cart && draft.cart.length > 0;
                    const isEditingTab = draft && draft.editingInvoiceId != null;

                    // Confirm message khác nhau cho tab chỉnh sửa
                    if (isEditingTab) {
                        if (!confirm(`Bạn có chắc muốn hủy chỉnh sửa hóa đơn ${draft.editingInvoiceCode}? Các thay đổi sẽ không được lưu.`)) {
                            return;
                        }
                        // Reset editing state
                        state.editingInvoiceId = null;
                        state.editingInvoiceCode = null;
                    } else if (hasItems) {
                        if (!confirm('Hóa đơn này có sản phẩm. Bạn có chắc muốn đóng?')) {
                            return;
                        }
                    }

                    // Kiểm tra trước khi xóa: có phải tab đang active không
                    const isActiveTab = tabId === state.activeInvoiceId;

                    // Lấy index của draft sắp bị xóa để tìm draft liền kề
                    const deletedIndex = state.invoiceDrafts.findIndex(item => item.id === tabId);

                    // Xóa draft khỏi danh sách
                    removeDraftById(tabId);

                    // Nếu đóng tab đang active, chuyển sang tab liền kề (không tạo mới)
                    if (isActiveTab) {
                        if (state.invoiceDrafts.length > 0) {
                            // Chuyển sang draft liền trước (index - 1), nếu không có thì lấy draft đầu tiên
                            const nextIndex = deletedIndex > 0 ? deletedIndex - 1 : 0;
                            const nextDraft = state.invoiceDrafts[nextIndex] || state.invoiceDrafts[0];
                            await restoreDraft(nextDraft);
                        } else {
                            // Không còn hóa đơn nào, chỉ clear form (không tạo mới)
                            clearCurrentForm({ keepVouchers: true });
                            updateInvoiceTabs();
                        }
                    }
                });
            });

            // Event: Đóng completed invoice
            DOM.invoiceTabBar.querySelectorAll('[data-close-completed]').forEach(closeBtn => {
                closeBtn.addEventListener('click', async (e) => {
                    e.stopPropagation();

                    console.log('Closing completed invoice tab');

                    // Đóng completed invoice và quay về draft đầu tiên (không tạo mới, không thêm vào pending)
                    state.activeInvoiceId = null;
                    state.activeInvoiceLabel = '';
                    state.lastInvoice = null;
                    state.lastPayload = null;

                    // Ẩn các phần hiển thị của hóa đơn đã thanh toán
                    if (DOM.receipt) DOM.receipt.style.display = 'none';
                    if (DOM.bankQrWrapper) DOM.bankQrWrapper.style.display = 'none';
                    if (DOM.paymentConfirmationStatus) DOM.paymentConfirmationStatus.style.display = 'none';

                    if (state.invoiceDrafts.length > 0) {
                        await restoreDraft(state.invoiceDrafts[0]);
                    } else {
                        // Không còn hóa đơn nào, chỉ clear form (không tạo mới)
                        clearCurrentForm({ keepVouchers: true });
                        updateInvoiceTabs();
                    }
                });
            });
        }

        function removeDraftById(id) {
            if (!id) return;
            const index = state.invoiceDrafts.findIndex(item => item.id === id);
            if (index >= 0) {
                state.invoiceDrafts.splice(index, 1);
                if (state.activeInvoiceId === id) {
                    state.activeInvoiceId = null;
                    state.activeInvoiceLabel = '';
                }

                // Reset counter về 0 nếu không còn hóa đơn nào
                if (state.invoiceDrafts.length === 0) {
                    state.invoiceCounter = 0;
                    // Xóa dữ liệu lưu trữ nếu không còn hóa đơn nào
                    clearLocalStorage();
                } else {
                    triggerAutoSave(); // Auto-save khi xóa draft
                }

                updateInvoiceTabs();
            }
        }

        function upsertActiveDraftFromForm() {
            if (!state.activeInvoiceId) {
                return null;
            }
            if (state.activeInvoiceId.startsWith('completed-')) {
                // Không lưu hóa đơn đã hoàn thành vào danh sách draft
                return null;
            }
            const draft = captureDraft();
            const index = state.invoiceDrafts.findIndex(item => item.id === draft.id);
            if (index >= 0) {
                state.invoiceDrafts[index] = draft;
            } else {
                state.invoiceDrafts.push(draft);
            }
            updateInvoiceTabs();
            triggerAutoSave(); // Auto-save khi cập nhật draft
            return draft;
        }

        function renderVoucherOptions() {
            if (!DOM.voucherSelect) return;
            if (!state.vouchers.length) {
                DOM.voucherSelect.innerHTML = '<option value="">Không có voucher khả dụng</option>';
                return;
            }
            DOM.voucherSelect.innerHTML = '<option value="">-- Chọn voucher --</option>' +
                state.vouchers.map(v => {
                    const code = v.code || 'N/A';
                    let mainText = '';
                    let detailText = '';

                    const voucherType = (v.type || v.voucherType || '').toLowerCase();

                    if (voucherType === 'percentage') {
                        // Voucher giảm theo %
                        const discountPercent = v.discountValue ? parseFloat(v.discountValue) : 0;
                        if (discountPercent > 0) {
                            mainText = `${code} - Giảm ${discountPercent}%`;
                        } else {
                            mainText = `${code} - Giảm theo %`;
                        }

                        // Dòng 2: loại giảm % | đơn tối thiểu | giảm tối đa
                        let detailParts = ['Giảm theo %'];
                        if (v.minOrder && v.minOrder > 0) {
                            detailParts.push(`đơn tối thiểu ${fmt(v.minOrder)}`);
                        }
                        if (v.maxDiscount && v.maxDiscount > 0) {
                            detailParts.push(`giảm tối đa ${fmt(v.maxDiscount)}`);
                        }
                        detailText = detailParts.join(' | ');
                    } else if (voucherType === 'fixed_amount') {
                        // Voucher giảm số tiền
                        const discountAmount = v.discountValue ? parseFloat(v.discountValue) : 0;

                        if (discountAmount > 0) {
                            mainText = `${code} - Giảm ${fmt(discountAmount)}`;
                        } else {
                            mainText = `${code} - Giảm số tiền`;
                        }

                        // Dòng 2: loại giảm tiền | đơn tối thiểu | giảm tối đa
                        let detailParts = ['Giảm số tiền'];
                        if (v.minOrder && v.minOrder > 0) {
                            detailParts.push(`đơn tối thiểu ${fmt(v.minOrder)}`);
                        }
                        if (discountAmount > 0) {
                            detailParts.push(`giảm tối đa ${fmt(discountAmount)}`);
                        }
                        detailText = detailParts.join(' | ');
                    } else {
                        mainText = `${code} - Voucher`;
                        detailText = `Loại: ${voucherType || 'N/A'}`;
                    }

                    // Tạo option với format 2 dòng
                    return `<option value="${v.voucherId}" 
                            data-type="${voucherType}"
                            data-min-order="${v.minOrder || ''}"
                            data-max-discount="${v.maxDiscount || ''}"
                            data-discount-value="${v.discountValue || ''}"
                            title="${mainText}${detailText ? ' - ' + detailText : ''}">${mainText}${detailText ? '\n' + detailText : ''}</option>`;
                }).join('');
        }

        function resetPendingDetail() {
            state.pendingSelectedIndex = null;
            if (DOM.pendingDetailPanel) {
                DOM.pendingDetailPanel.style.display = 'none';
            }
            if (DOM.pendingDetailContent) {
                DOM.pendingDetailContent.innerHTML = '';
            }
            if (DOM.pendingDetailActions) {
                DOM.pendingDetailActions.innerHTML = '';
            }
            if (DOM.pendingDetailPlaceholder) {
                DOM.pendingDetailPlaceholder.style.display = 'block';
            }
        }

        function renderDetailRow(label, value) {
            return `<div class="detail-row"><span>${label}:</span><strong>${value}</strong></div>`;
        }

        function renderDraftDetail(draft) {
            const voucherLabel = draft.selectedVoucher
                ? `${draft.selectedVoucher.code || ''} ${draft.selectedVoucher.name ? `- ${draft.selectedVoucher.name}` : ''}`.trim()
                : 'Không áp dụng';
            const customer = draft.customerMode === 'existing' ? draft.existingCustomer : draft.newCustomer;
            // existingCustomer có customerName, newCustomer có name
            const customerName = customer?.customerName || customer?.name || 'Khách lẻ';
            const customerPhone = customer?.phoneNumber || customer?.phone || '';
            const items = (draft.cart || []).map(item =>
                `<li>${item.productName} (${item.colorName || '-'} - ${normalizeSizeLabel(item.sizeName)}) x${item.qty} — ${fmt(item.price * item.qty)}</li>`
            ).join('');
            const subTotal = draft.cart.reduce((sum, item) => sum + Number(item.price || 0) * Number(item.qty || 0), 0);
            const discount = draft.voucherDiscount || calculateVoucherDiscount(draft.selectedVoucher, subTotal);
            const shipping = draft.shippingFee || 0;
            const total = draft.totalAmount != null ? draft.totalAmount : Math.max(subTotal - discount + shipping, 0);
            return `
            ${renderDetailRow('Khách hàng', customerPhone ? `${customerName} (${customerPhone})` : customerName)}
            ${renderDetailRow('Tạm tính', fmt(subTotal))}
            ${renderDetailRow('Voucher', voucherLabel)}
            ${renderDetailRow('Giảm giá', fmt(discount))}
            ${renderDetailRow('Ghi chú', draft.note || 'Không')}
            ${renderDetailRow('Thành tiền', fmt(total))}
            <div class="pending-detail-items">
                <div class="fw-semibold mb-2">Sản phẩm:</div>
                <ul class="list-unstyled mb-0">${items || '<li class="text-muted">Chưa có sản phẩm</li>'}</ul>
            </div>
        `;
        }

        function renderCompletedDetail(invoice, payload) {
            const voucherLabel = invoice.voucherCode ? `${invoice.voucherCode}${invoice.voucherName ? ` - ${invoice.voucherName}` : ''}` : 'Không áp dụng';
            const customerName = payload?.customerDisplayName || invoice.recipientName || 'Khách lẻ';
            const customerPhone = payload?.customerDisplayPhone || invoice.recipientPhone || '';
            const items = (invoice.items || []).map(item =>
                `<li>${item.productName} (${item.color || '-'} - ${normalizeSizeLabel(item.size)}) x${item.quantity} — ${fmt(item.lineTotal)}</li>`
            ).join('');
            return `
            ${renderDetailRow('Mã hóa đơn', invoice.invoiceCode)}
            ${renderDetailRow('Khách hàng', customerPhone ? `${customerName} (${customerPhone})` : customerName)}
            ${renderDetailRow('Tạm tính', fmt(invoice.lineTotal))}
            ${renderDetailRow('Voucher', voucherLabel)}
            ${renderDetailRow('Giảm giá', fmt(invoice.voucherDiscount || 0))}
            ${renderDetailRow('Thành tiền', fmt(invoice.totalAmount))}
            <div class="pending-detail-items">
                <div class="fw-semibold mb-2">Sản phẩm:</div>
                <ul class="list-unstyled mb-0">${items || '<li class="text-muted">Không có sản phẩm</li>'}</ul>
            </div>
        `;
        }

        function showPendingDetail(entry, index) {
            state.pendingSelectedIndex = index;
            if (DOM.pendingDetailPlaceholder) {
                DOM.pendingDetailPlaceholder.style.display = 'none';
            }
            if (DOM.pendingDetailPanel) {
                DOM.pendingDetailPanel.style.display = 'block';
            }
            if (DOM.pendingDetailContent) {
                DOM.pendingDetailContent.innerHTML = entry.type === 'draft'
                    ? renderDraftDetail(entry.draft)
                    : renderCompletedDetail(entry.invoice, entry.payload);
            }
            if (DOM.pendingDetailActions) {
                let actionsHtml = '';
                if (entry.type === 'draft') {
                    // Check if this is a PENDING_PAYMENT draft
                    const isPendingPayment = entry.draft && entry.draft.status === 'PENDING_PAYMENT';

                    if (isPendingPayment) {
                        // For pending payment drafts, show confirm payment button
                        actionsHtml = `
                        <button class="btn btn-success" data-confirm-payment="${index}">
                            <i class="bi bi-check-circle me-1"></i>Xác nhận đã thanh toán
                        </button>
                        <button class="btn btn-outline-secondary" data-view-invoice="${index}">
                            <i class="bi bi-receipt me-1"></i>Xem hóa đơn
                        </button>
                    `;
                    } else {
                        // For regular drafts, show resume button
                        actionsHtml = `
                        <button class="btn btn-primary" data-resume-draft="${index}">
                            <i class="bi bi-arrow-clockwise me-1"></i>Tiếp tục hóa đơn
                        </button>
                    `;
                    }
                } else {
                    actionsHtml = `
                    <button class="btn btn-success" data-pay-from-pending="${index}">
                        <i class="bi bi-cash-coin me-1"></i>Thanh toán
                    </button>
                    <button class="btn btn-outline-primary" data-open-completed="${index}">
                        <i class="bi bi-box-arrow-up-right me-1"></i>Hiển thị ngoài màn hình
                    </button>
                `;
                }
                DOM.pendingDetailActions.innerHTML = actionsHtml;
            }
            attachPendingDetailEvents();
        }

        function attachPendingDetailEvents() {
            if (!DOM.pendingDetailActions) return;

            // Remove old event listeners by cloning node (prevent duplicate listeners)
            const oldActions = DOM.pendingDetailActions;
            const newActions = oldActions.cloneNode(true);
            oldActions.parentNode.replaceChild(newActions, oldActions);
            DOM.pendingDetailActions = newActions;

            DOM.pendingDetailActions.querySelectorAll('[data-resume-draft]').forEach(btn => {
                btn.addEventListener('click', async () => {
                    const index = Number(btn.dataset.resumeDraft);
                    await resumePendingDraft(index);
                });
            });
            DOM.pendingDetailActions.querySelectorAll('[data-open-completed]').forEach(btn => {
                btn.addEventListener('click', () => {
                    const index = Number(btn.dataset.openCompleted);
                    openCompletedInvoice(index);
                });
            });
            DOM.pendingDetailActions.querySelectorAll('[data-confirm-payment]').forEach(btn => {
                btn.addEventListener('click', async () => {
                    const index = Number(btn.dataset.confirmPayment);
                    await confirmPendingPayment(index);
                });
            });
            DOM.pendingDetailActions.querySelectorAll('[data-view-invoice]').forEach(btn => {
                btn.addEventListener('click', () => {
                    const index = Number(btn.dataset.viewInvoice);
                    viewPendingPaymentInvoice(index);
                });
            });
            DOM.pendingDetailActions.querySelectorAll('[data-pay-from-pending]').forEach(btn => {
                btn.addEventListener('click', async () => {
                    const index = Number(btn.dataset.payFromPending);
                    await payFromPendingInvoice(index);
                });
            });
        }

        function clearCurrentForm(options = {}) {
            const { keepVouchers = false, keepDraftId = false } = options;
            state.cart = [];
            state.selectedCustomer = null;
            state.selectedVoucher = null;
            state.voucherDiscount = 0;
            state.shippingFee = 0;
            state.lastInvoice = null;
            state.lastPayload = null;

            if (keepVouchers) {
                renderVoucherOptions();
            } else if (DOM.voucherSelect) {
                DOM.voucherSelect.innerHTML = '<option value="">Đang tải...</option>';
            }
            if (DOM.voucherSelect) DOM.voucherSelect.value = '';
            if (DOM.voucherHelper) {
                DOM.voucherHelper.textContent = 'Chưa chọn voucher';
                DOM.voucherHelper.classList.remove('text-danger');
            }
            if (DOM.voucherDiscount) DOM.voucherDiscount.textContent = fmt(0);

            if (DOM.customerExisting) DOM.customerExisting.checked = true;
            if (DOM.customerNew) DOM.customerNew.checked = false;
            if (DOM.existingCustomerBox) DOM.existingCustomerBox.style.display = 'block';
            if (DOM.newCustomerBox) DOM.newCustomerBox.style.display = 'none';
            if (DOM.customerSearch) DOM.customerSearch.value = '';
            if (DOM.customerResultBody) DOM.customerResultBody.innerHTML = '<tr class="text-center text-muted"><td colspan="5">Chưa tìm kiếm</td></tr>';
            if (DOM.selectedCustomerInfo) DOM.selectedCustomerInfo.style.display = 'none';
            if (DOM.selectedCustomerId) DOM.selectedCustomerId.value = '';

            if (DOM.customerName) DOM.customerName.value = '';
            if (DOM.customerPhone) DOM.customerPhone.value = '';
            if (DOM.customerEmail) DOM.customerEmail.value = '';
            if (DOM.customerStreet) DOM.customerStreet.value = '';
            if (DOM.customerProvince) {
                DOM.customerProvince.selectedIndex = 0;
                DOM.customerProvince.dispatchEvent(new Event('change'));
            }
            if (DOM.customerDistrict) {
                DOM.customerDistrict.selectedIndex = 0;
                DOM.customerDistrict.disabled = true;
            }
            if (DOM.customerWard) {
                DOM.customerWard.selectedIndex = 0;
                DOM.customerWard.disabled = true;
            }
            if (DOM.customerAddress) DOM.customerAddress.value = '';

            // Delivery đã bị xóa - không còn recipient fields

            if (DOM.paymentCash) DOM.paymentCash.checked = true;
            if (DOM.paymentBank) DOM.paymentBank.checked = false;

            if (DOM.amountReceived) DOM.amountReceived.value = 0;
            if (DOM.bankNotice) DOM.bankNotice.style.display = 'none';
            if (DOM.orderNote) DOM.orderNote.value = '';
            // DOM.shippingFee element đã bị xóa

            if (DOM.bankQrWrapper) DOM.bankQrWrapper.style.display = 'none';
            if (DOM.bankQrImage) DOM.bankQrImage.src = '';
            if (DOM.bankQrLink) {
                DOM.bankQrLink.style.display = 'none';
                DOM.bankQrLink.href = '#';
            }
            if (DOM.receipt) DOM.receipt.style.display = 'none';

            renderCart();
            updateTotals();
        }

        function calculateVoucherDiscount(voucher, subTotal) {
            if (!voucher) return 0;
            const minOrder = Number(voucher.minOrder || 0);
            if (minOrder > 0 && subTotal < minOrder) {
                return 0;
            }
            let discount = 0;
            const voucherType = (voucher.type || voucher.voucherType || '').toLowerCase();

            if (voucherType === 'percentage') {
                // Voucher giảm theo %
                const percent = Number(voucher.discountValue || 0);
                if (percent > 0) {
                    discount = subTotal * percent / 100;
                    const max = Number(voucher.maxDiscount || 0);
                    if (max > 0) {
                        discount = Math.min(discount, max);
                    }
                }
            } else if (voucherType === 'fixed_amount') {
                // Voucher giảm số tiền
                discount = Number(voucher.discountValue || 0);
            } else {
                // Fallback: thử dùng discountValue nếu có
                discount = Number(voucher.discountValue || 0);
            }
            discount = Math.max(0, Math.min(discount, subTotal));
            return discount;
        }

        async function createNewInvoiceSession() {
            // Chỉ lưu draft cũ nếu đã có hóa đơn đang active
            if (state.activeInvoiceId && state.cart.length > 0) {
                upsertActiveDraftFromForm();
            }

            // Tìm số hóa đơn nhỏ nhất còn trống
            let nextNumber = 1;
            if (state.invoiceDrafts.length > 0) {
                // Lấy danh sách số hóa đơn đang có
                const existingNumbers = state.invoiceDrafts
                    .map(draft => {
                        const match = draft.label.match(/Hóa đơn (\d+)/);
                        return match ? parseInt(match[1]) : 0;
                    })
                    .filter(num => num > 0)
                    .sort((a, b) => a - b);

                // Tìm số nhỏ nhất còn trống
                for (let i = 1; i <= existingNumbers.length + 1; i++) {
                    if (!existingNumbers.includes(i)) {
                        nextNumber = i;
                        break;
                    }
                }
            }

            state.invoiceCounter = nextNumber;

            const newDraft = {
                id: `draft-${Date.now()}-${state.invoiceCounter}`,
                label: `Hóa đơn ${state.invoiceCounter}`,
                createdAt: new Date().toISOString(),
                cart: [],
                subTotal: 0,
                voucherDiscount: 0,
                totalAmount: 0,
                amountReceived: 0,
                note: '',
                paymentMethod: 'cash',
                delivery: false,
                shippingFee: 0,
                deliveryInfo: {
                    recipientName: '',
                    recipientPhone: '',
                    recipientEmail: '',
                    recipientAddress: ''
                },
                customerMode: 'existing',
                existingCustomer: null,
                newCustomer: null,
                selectedVoucher: null
            };
            state.invoiceDrafts.push(newDraft);
            sortInvoiceDrafts(); // Sắp xếp lại sau khi thêm draft mới
            await restoreDraft(newDraft);

            // Luôn load và render sản phẩm
            if (!state.products.length) {
                await loadProducts();
            } else {
                renderProducts(state.groupedProducts);
            }

            // Chỉ load voucher khi có sản phẩm trong giỏ hàng
            if (state.cart.length > 0) {
                if (!state.vouchers.length) {
                    await loadVouchers();
                } else {
                    renderVoucherOptions();
                }
            } else {
                // Ẩn voucher khi không có sản phẩm
                const voucherWrapper = document.querySelector('.voucher-select-wrapper');
                if (voucherWrapper) {
                    voucherWrapper.style.display = 'none';
                }
                state.vouchers = [];
            }

            // Auto-save sau khi tạo invoice session mới
            triggerAutoSave();
        }

        // Loading state tracker để tránh duplicate requests
        let isLoadingProducts = false;
        let lastSearchKeyword = null;

        async function loadProducts(keyword = '') {
            // Tránh gọi API trùng lặp với cùng keyword
            if (isLoadingProducts && keyword === lastSearchKeyword) {
                console.log('⏳ Đang tải sản phẩm, bỏ qua request trùng lặp');
                return;
            }

            isLoadingProducts = true;
            lastSearchKeyword = keyword;

            DOM.emptyState.style.display = 'none';
            DOM.productList.innerHTML = `
                <div class="col-12 text-center py-5">
                    <div class="spinner-border text-primary" role="status">
                        <span class="visually-hidden">Đang tải...</span>
                    </div>
                    <p class="text-muted mt-2">Đang tải sản phẩm...</p>
                </div>
            `;

            let url = '/pos/api/products';
            if (keyword) {
                url += `?q=${encodeURIComponent(keyword)}`;
            }

            try {
                const res = await fetch(url);
                if (!res.ok) throw new Error('Không thể tải sản phẩm');
                const data = await res.json();

                // Cache dữ liệu sản phẩm
                state.products = (data || []).map(product => ({
                    ...product,
                    sizeName: normalizeSizeLabel(product.sizeName)
                }));
                state.groupedProducts = buildProductGroups(state.products);
                extractBrands(state.groupedProducts);
                renderBrandFilter();
                applyBrandFilter();

                // Hiển thị số lượng sản phẩm tìm được
                if (keyword && state.groupedProducts.length === 0) {
                    DOM.productList.innerHTML = `
                        <div class="col-12 text-center py-5">
                            <i class="bi bi-search fs-1 text-muted"></i>
                            <p class="text-muted mt-2">Không tìm thấy sản phẩm với từ khóa "${keyword}"</p>
                            <button class="btn btn-outline-primary btn-sm" onclick="document.getElementById('search').value=''; this.closest('.pos-shell').querySelector('#btnReload')?.click();">
                                <i class="bi bi-arrow-clockwise"></i> Xem tất cả
                            </button>
                        </div>
                    `;
                }
            } catch (err) {
                console.error('❌ Lỗi tải sản phẩm:', err);
                state.products = [];
                state.groupedProducts = [];
                state.productCache.clear();
                state.groupLookup = new Map();
                DOM.productList.innerHTML = `
                    <div class="col-12 text-center py-5">
                        <i class="bi bi-exclamation-triangle fs-1 text-danger"></i>
                        <p class="text-danger mt-2">Không thể tải sản phẩm</p>
                        <button class="btn btn-outline-danger btn-sm" onclick="location.reload()">
                            <i class="bi bi-arrow-clockwise"></i> Thử lại
                        </button>
                    </div>
                `;
                renderProductSelection([]);
            } finally {
                isLoadingProducts = false;
            }
        }

        function extractBrands(groups) {
            state.brands.clear();
            groups.forEach(group => {
                if (group.brandName) {
                    state.brands.add(group.brandName);
                }
            });
        }

        function renderBrandFilter() {
            if (!DOM.brandFilter) return;
            const brands = Array.from(state.brands).sort();
            DOM.brandFilter.innerHTML = '<option value="">Tất cả thương hiệu</option>' +
                brands.map(brand => `<option value="${brand}">${brand}</option>`).join('');
        }

        function applyBrandFilter() {
            const selectedBrand = DOM.brandFilter ? DOM.brandFilter.value : '';
            if (!selectedBrand) {
                state.filteredGroupedProducts = state.groupedProducts;
            } else {
                state.filteredGroupedProducts = state.groupedProducts.filter(group =>
                    group.brandName === selectedBrand
                );
            }
            renderProducts(state.filteredGroupedProducts);
        }

        function buildProductGroups(products) {
            const lookup = new Map();
            const groups = [];

            // Nhóm theo productId (không bao gồm màu)
            for (const product of products) {
                const key = `${product.productId || 0}`;
                let group = lookup.get(key);
                if (!group) {
                    group = {
                        key,
                        productId: product.productId,
                        productCode: product.productCode,
                        productName: product.productName,
                        brandName: product.brandName,
                        categoryName: product.categoryName,
                        typeName: product.typeName,
                        imageUrl: product.imageUrl,
                        colors: new Map(), // Map<colorName, colorGroup>
                        availableColors: [], // Danh sách màu có sẵn
                        selectedColor: null,
                        variants: [],
                        variantMap: new Map(),
                        defaultVariant: null
                    };
                    lookup.set(key, group);
                    groups.push(group);
                }

                // Thêm màu vào nhóm
                const colorName = product.colorName || '';
                if (!group.colors.has(colorName)) {
                    group.colors.set(colorName, {
                        colorName,
                        variants: [],
                        variantMap: new Map(),
                        defaultVariant: null,
                        imageUrl: product.imageUrl
                    });
                    group.availableColors.push(colorName);
                }

                const colorGroup = group.colors.get(colorName);
                const variant = { ...product };
                colorGroup.variants.push(variant);
                colorGroup.variantMap.set(variant.sizeName, variant);

                if (!colorGroup.imageUrl && variant.imageUrl) {
                    colorGroup.imageUrl = variant.imageUrl;
                }
                if (!group.imageUrl && variant.imageUrl) {
                    group.imageUrl = variant.imageUrl;
                }
            }

            // Xử lý mỗi nhóm sản phẩm
            groups.forEach(group => {
                // Chọn màu mặc định (màu đầu tiên có hàng hoặc màu đầu tiên)
                group.selectedColor = group.availableColors[0] || '';
                const selectedColorGroup = group.colors.get(group.selectedColor);

                if (selectedColorGroup) {
                    selectedColorGroup.variants.sort((a, b) => sizeComparator(a.sizeName, b.sizeName));
                    selectedColorGroup.defaultVariant = chooseDefaultVariant(selectedColorGroup.variants);

                    // Copy thông tin từ color group lên group chính
                    group.colorName = group.selectedColor;
                    group.variants = selectedColorGroup.variants;
                    group.variantMap = selectedColorGroup.variantMap;
                    group.defaultVariant = selectedColorGroup.defaultVariant;
                    group.imageUrl = selectedColorGroup.imageUrl || group.imageUrl;
                }
            });

            state.groupLookup = lookup;
            return groups;
        }

        function sizeComparator(a, b) {
            const rankA = sizeRank(a);
            const rankB = sizeRank(b);
            if (rankA !== rankB) {
                return rankA - rankB;
            }
            return normalizeSizeLabel(a).localeCompare(normalizeSizeLabel(b), 'vi', { numeric: true, sensitivity: 'base' });
        }

        function sizeRank(size) {
            const normalized = normalizeSizeLabel(size);
            const idx = SIZE_PRIORITY.indexOf(normalized);
            return idx === -1 ? SIZE_PRIORITY.length + 1 : idx;
        }

        function chooseDefaultVariant(variants) {
            return variants.find(item => Number(item.quantity || 0) > 0) || variants[0] || null;
        }

        function buildColorOptions(group, selectedColor) {
            if (!group.availableColors || group.availableColors.length === 0) {
                return '<option value="">Không có màu</option>';
            }
            return group.availableColors.map(color => {
                const selected = color === selectedColor ? ' selected' : '';
                return `<option value="${color}"${selected}>${color}</option>`;
            }).join('');
        }

        function buildSizeOptions(group, selectedSize) {
            if (!group || !group.variantMap || group.variantMap.size === 0) {
                return '<option value="">Không có size</option>';
            }

            // Lấy tất cả size từ variantMap (dữ liệu thực từ database)
            const allSizes = Array.from(group.variantMap.keys());

            // Sắp xếp size theo thứ tự ưu tiên
            allSizes.sort((a, b) => sizeComparator(a, b));

            // Tạo options từ tất cả size có trong database
            const options = allSizes.map(size => {
                const selected = size === selectedSize ? ' selected' : '';
                const variant = group.variantMap.get(size);
                const stock = variant ? variant.quantity || 0 : 0;
                const stockInfo = stock > 0 ? ` (Còn ${stock})` : ' (Hết hàng)';
                return `<option value="${size}"${selected}>${size}${stockInfo}</option>`;
            });

            return options.join('');
        }

        function getVariantForGroup(groupKey, size) {
            const group = state.groupLookup.get(groupKey);
            if (!group) {
                return null;
            }

            // CHỈ trả về variant thực tế từ database
            if (size && group.variantMap.has(size)) {
                return group.variantMap.get(size);
            }

            // Nếu không có size được chọn, trả về variant mặc định
            return group.defaultVariant || group.variants[0] || null;
        }

        function updateCardVariantDisplay(groupKey, variant) {
            const priceEl = DOM.productList.querySelector(`[data-price="${groupKey}"]`);
            const stockEl = DOM.productList.querySelector(`[data-stock="${groupKey}"]`);
            const labelEl = DOM.productList.querySelector(`[data-variant-label="${groupKey}"]`);

            // Debug: Log khi cập nhật badge
            console.log(`🔄 Update badge for ${groupKey}:`, {
                variant: variant ? {size: variant.sizeName, qty: variant.quantity, price: variant.price} : null,
                hasStock: variant && Number(variant.quantity || 0) > 0
            });

            // Update price with promotion info
            if (priceEl && variant) {
                const originalPrice = variant.price || 0;
                const productDetailId = variant.productDetailId;

                // Check if promotion is cached
                const promo = state.promotionCache.get(productDetailId);
                if (promo) {
                    const priceInfo = computeDiscountedPrice(originalPrice, promo);
                    if (priceInfo.hasPromotion && promo.type !== 'buy_x_get_y') {
                        priceEl.innerHTML = `<div><strong class="text-primary">${fmt(priceInfo.finalPrice)}</strong> <small class="text-muted text-decoration-line-through">${fmt(priceInfo.originalPrice)}</small></div>`;
                    } else {
                        priceEl.innerHTML = `<strong class="text-primary">${fmt(priceInfo.originalPrice)}</strong>`;
                    }
                } else {
                    // Load promotion async
                    priceEl.innerHTML = `<strong class="text-primary">${fmt(originalPrice)}</strong>`;
                    if (productDetailId) {
                        getPromotionInfo(productDetailId).then(promo => {
                            if (promo) {
                                const card = DOM.productList.querySelector(`[data-group="${groupKey}"]`);
                                if (card) {
                                    const priceEl = card.querySelector(`[data-price="${groupKey}"]`);
                                    if (priceEl) {
                                        const priceInfo = computeDiscountedPrice(originalPrice, promo);
                                        if (priceInfo.hasPromotion && promo.type !== 'buy_x_get_y') {
                                            priceEl.innerHTML = `<div><strong class="text-primary">${fmt(priceInfo.finalPrice)}</strong> <small class="text-muted text-decoration-line-through">${fmt(priceInfo.originalPrice)}</small></div>`;
                                        }
                                    }
                                }
                            }
                        }).catch(err => console.error('Error loading promotion:', err));
                    }
                }
            } else if (priceEl) {
                priceEl.innerHTML = `<strong class="text-primary">${fmt(0)}</strong>`;
            }

            if (stockEl) {
                if (variant && Number(variant.quantity || 0) > 0) {
                    stockEl.className = 'badge text-bg-success badge-pill';
                    stockEl.textContent = `Còn ${variant.quantity}`;
                } else {
                    stockEl.className = 'badge text-bg-danger badge-pill';
                    stockEl.textContent = 'Hết hàng';
                }
            }
            if (labelEl) {
                const group = state.groupLookup.get(groupKey);
                const labelParts = [];
                if (group?.colorName) {
                    labelParts.push(group.colorName);
                }
                if (variant?.sizeName) {
                    labelParts.push(variant.sizeName);
                }
                labelEl.textContent = labelParts.join(' • ') || group?.colorName || '';
            }

            // Update promotion badge
            const card = DOM.productList.querySelector(`[data-group="${groupKey}"]`);
            if (card && variant && variant.productDetailId) {
                const titleElement = card.querySelector('.pos-product-title');
                if (titleElement) {
                    // Remove ALL existing promotion badges
                    const allBadges = card.querySelectorAll('.badge');
                    allBadges.forEach(badge => {
                        const classes = badge.classList;
                        if (classes.contains('bg-danger') ||
                            classes.contains('bg-warning') ||
                            classes.contains('bg-success') ||
                            classes.contains('bg-info')) {
                            const text = badge.textContent || '';
                            if (!text.includes('Còn') && !text.includes('Hết')) {
                                badge.remove();
                            }
                        }
                    });

                    // Add new badge if promotion exists
                    const promo = state.promotionCache.get(variant.productDetailId);
                    if (promo) {
                        const badge = getPromotionBadgeHTML(variant.productDetailId);
                        if (badge) {
                            titleElement.insertAdjacentHTML('afterend', badge);
                        }
                    } else {
                        // Load promotion async nếu chưa có trong cache
                        getPromotionInfo(variant.productDetailId).then(promo => {
                            if (promo) {
                                const card = DOM.productList.querySelector(`[data-group="${groupKey}"]`);
                                if (card) {
                                    const titleElement = card.querySelector('.pos-product-title');
                                    if (titleElement) {
                                        // Xóa badges cũ trước
                                        const allBadges = card.querySelectorAll('.badge');
                                        allBadges.forEach(badge => {
                                            const classes = badge.classList;
                                            if (classes.contains('bg-danger') ||
                                                classes.contains('bg-warning') ||
                                                classes.contains('bg-success') ||
                                                classes.contains('bg-info')) {
                                                const text = badge.textContent || '';
                                                if (!text.includes('Còn') && !text.includes('Hết')) {
                                                    badge.remove();
                                                }
                                            }
                                        });

                                        const badge = getPromotionBadgeHTML(variant.productDetailId);
                                        if (badge) {
                                            titleElement.insertAdjacentHTML('afterend', badge);
                                        }
                                    }

                                    // Update price display
                                    const priceElement = card.querySelector(`[data-price="${groupKey}"]`);
                                    if (priceElement) {
                                        const priceInfo = computeDiscountedPrice(variant.price || 0, promo);
                                        if (priceInfo.hasPromotion && promo.type !== 'buy_x_get_y') {
                                            priceElement.innerHTML = `<div><strong class="text-primary">${fmt(priceInfo.finalPrice)}</strong> <small class="text-muted text-decoration-line-through">${fmt(priceInfo.originalPrice)}</small></div>`;
                                        }
                                    }
                                }
                            }
                        }).catch(err => console.error('Error loading promotion:', err));
                    }
                }
            }
        }

        function handleProductColorChange(event) {
            const groupKey = event.target.dataset.group;
            const selectedColor = event.target.value;
            const group = state.groupLookup.get(groupKey);

            if (!group || !group.colors.has(selectedColor)) {
                return;
            }

            // Cập nhật màu đã chọn
            group.selectedColor = selectedColor;
            const colorGroup = group.colors.get(selectedColor);

            // Cập nhật thông tin group
            group.colorName = selectedColor;
            group.variants = colorGroup.variants;
            group.variantMap = colorGroup.variantMap;
            group.defaultVariant = colorGroup.defaultVariant;
            group.imageUrl = colorGroup.imageUrl || group.imageUrl;

            // Cập nhật size options
            const card = event.target.closest('.product-card');
            const sizeSelect = card.querySelector('.product-size');
            if (sizeSelect) {
                const currentSize = sizeSelect.value;
                let newVariant;

                // Nếu size hiện tại tồn tại trong màu mới, giữ nguyên
                if (group.variantMap.has(currentSize)) {
                    newVariant = group.variantMap.get(currentSize);
                } else {
                    // Nếu không, chọn size đầu tiên có sẵn (đã sắp xếp)
                    const allSizes = Array.from(group.variantMap.keys());
                    allSizes.sort((a, b) => sizeComparator(a, b));
                    const firstSize = allSizes[0];
                    newVariant = firstSize ? group.variantMap.get(firstSize) : null;
                }

                sizeSelect.innerHTML = buildSizeOptions(group, newVariant ? newVariant.sizeName : null);
                updateCardVariantDisplay(groupKey, newVariant);
            }

            // Cập nhật hình ảnh
            const img = card.querySelector('img');
            if (img && group.imageUrl) {
                img.src = group.imageUrl;
            }
        }

        function handleProductSizeChange(event) {
            const select = event.target;
            if (!select || !select.dataset.group) {
                return;
            }
            const groupKey = select.dataset.group;
            const variant = getVariantForGroup(groupKey, select.value);
            updateCardVariantDisplay(groupKey, variant);
        }

        function addGroupVariantToCart(groupKey) {
            const select = DOM.productList.querySelector(`.product-size[data-group="${groupKey}"]`);
            const size = select ? select.value : null;
            const variant = getVariantForGroup(groupKey, size);
            if (!variant) {
                alert('Không tìm thấy size phù hợp cho sản phẩm.');
                return;
            }

            // Bỏ qua kiểm tra và cho phép thêm trực tiếp

            addToCart(variant);
        }

        function renderProducts(groups) {
            if (!groups.length) {
                DOM.productList.innerHTML = '';
                DOM.emptyState.style.display = 'block';
                const emptyTitle = DOM.emptyState.querySelector('p');
                const emptySub = DOM.emptyState.querySelector('small');
                if (emptyTitle) {
                    emptyTitle.textContent = 'Không tìm thấy sản phẩm phù hợp.';
                }
                if (emptySub) {
                    emptySub.textContent = 'Hãy thử từ khóa khác hoặc kiểm tra trạng thái sản phẩm.';
                }
                renderProductSelection([]);
                return;
            }
            DOM.emptyState.style.display = 'none';
            state.productCache.clear();
            const cards = groups.map(group => {
                // Lấy tất cả size từ variantMap và sắp xếp theo SIZE_PRIORITY
                let firstAvailableSize = null;
                if (group.variantMap && group.variantMap.size > 0) {
                    const allSizes = Array.from(group.variantMap.keys());
                    allSizes.sort((a, b) => sizeComparator(a, b));
                    firstAvailableSize = allSizes[0]; // Lấy size đầu tiên sau khi sắp xếp
                }

                // Lấy variant theo size đầu tiên (đã được sắp xếp)
                const variant = firstAvailableSize && group.variantMap && group.variantMap.has(firstAvailableSize)
                    ? group.variantMap.get(firstAvailableSize)
                    : (group.defaultVariant || group.variants[0] || null);

                const metaLine = [group.brandName, group.categoryName, group.typeName].filter(Boolean).join(' • ');
                const variantLine = [group.colorName, variant ? variant.sizeName : null].filter(Boolean).join(' • ');

                // Debug: Log thông tin variant để kiểm tra
                console.log(`📦 Rendering ${group.productName}:`, {
                    firstSize: firstAvailableSize,
                    variantSize: variant?.sizeName,
                    quantity: variant?.quantity,
                    hasStock: variant && Number(variant.quantity || 0) > 0
                });

                const stockBadge = variant && Number(variant.quantity || 0) > 0
                    ? `<span class="badge text-bg-success badge-pill" data-stock="${group.key}">Còn ${variant.quantity}</span>`
                    : `<span class="badge text-bg-danger badge-pill" data-stock="${group.key}">${variant ? 'Hết hàng' : 'Không có hàng'}</span>`;
                const colorOptions = buildColorOptions(group, group.selectedColor);
                const sizeOptions = buildSizeOptions(group, variant ? variant.sizeName : null);

                // Lấy promotion info nếu có (chỉ cho variant hiện tại được chọn)
                // KHÔNG render badge trong HTML ban đầu, sẽ render sau khi load xong promotion
                let promotionBadge = '';
                let displayPrice = { price: variant ? variant.price : 0, originalPrice: variant ? variant.price : 0, hasPromotion: false };

                // CHỈ load promotion cho variant hiện tại được chọn (variant đầu tiên)
                if (variant && variant.productDetailId) {
                    // Kiểm tra cache trước
                    const cachedPromo = state.promotionCache.get(variant.productDetailId);
                    if (cachedPromo) {
                        // Chỉ render badge nếu đã có trong cache
                        promotionBadge = getPromotionBadgeHTML(variant.productDetailId);
                        displayPrice = computeDiscountedPrice(variant.price || 0, cachedPromo);
                    }
                    // Nếu chưa có trong cache, KHÔNG render badge ban đầu
                    // Sẽ load async và update sau
                }

                return `<div class="col">
                <div class="product-card" data-group="${group.key}">
                    <img src="${group.imageUrl || 'https://placehold.co/400x400?text=No+Image'}" alt="${group.productName || ''}">
                    <div>
                        <h6 class="fw-semibold mb-1 text-truncate pos-product-title" title="${group.productName || ''}">${group.productName || ''}</h6>
                        ${promotionBadge}
                        <div class="text-muted small mb-1">${metaLine || '&nbsp;'}</div>
                        <div class="text-muted small mb-2" data-variant-label="${group.key}">${variantLine || group.colorName || ''}</div>
                        <div class="mb-2">
                            <label class="form-label small mb-1">Màu sắc</label>
                            <select class="form-select form-select-sm product-color mb-2" data-group="${group.key}">
                                ${colorOptions}
                            </select>
                            <label class="form-label small mb-1">Kích thước</label>
                            <select class="form-select form-select-sm product-size" data-group="${group.key}">
                                ${sizeOptions}
                            </select>
                        </div>
                        <div class="d-flex justify-content-between align-items-center">
                            <div data-price="${group.key}">
                                ${displayPrice.hasPromotion
                    ? `<div><strong class="text-primary">${fmt(displayPrice.price)}</strong> <small class="text-muted text-decoration-line-through">${fmt(displayPrice.originalPrice)}</small></div>`
                    : `<strong class="text-primary">${fmt(displayPrice.price)}</strong>`}
                            </div>
                            ${stockBadge}
                        </div>
                    </div>
                    <button class="btn btn-outline-primary w-100 mt-auto" data-add-group="${group.key}">
                        <i class="bi bi-cart-plus me-1"></i>Thêm vào giỏ
                    </button>
                </div>
            </div>`;
            }).join('');
            DOM.productList.innerHTML = cards;
            groups.forEach(group => {
                // Cache tất cả variants của tất cả màu
                if (group.colors) {
                    group.colors.forEach(colorGroup => {
                        colorGroup.variants.forEach(variant => {
                            state.productCache.set(variant.productDetailId, {
                                ...variant,
                                sizeName: normalizeSizeLabel(variant.sizeName)
                            });
                        });
                    });
                } else {
                    // Fallback cho cấu trúc cũ
                    group.variants.forEach(variant => {
                        state.productCache.set(variant.productDetailId, {
                            ...variant,
                            sizeName: normalizeSizeLabel(variant.sizeName)
                        });
                    });
                }
            });
            DOM.productList.querySelectorAll('.product-color').forEach(select => {
                select.addEventListener('change', handleProductColorChange);
            });
            DOM.productList.querySelectorAll('.product-size').forEach(select => {
                select.addEventListener('change', handleProductSizeChange);

                // Trigger update ngay sau khi render để hiển thị đúng tồn kho của size được chọn
                const groupKey = select.dataset.group;
                const selectedSize = select.value;
                if (groupKey && selectedSize) {
                    const variant = getVariantForGroup(groupKey, selectedSize);
                    updateCardVariantDisplay(groupKey, variant);
                }
            });
            DOM.productList.querySelectorAll('[data-add-group]').forEach(btn => {
                btn.addEventListener('click', () => addGroupVariantToCart(btn.dataset.addGroup));
            });

            // Load promotion info for all variants after rendering
            loadPromotionsForAllVariants(groups);

            renderProductSelection(state.groupedProducts);
        }

        // Load promotion info for ALL variants in all groups
        async function loadPromotionsForAllVariants(groups) {
            const productDetailIds = new Map(); // Map: productDetailId -> {groupKey, price, isSelected}

            // Collect TẤT CẢ product detail IDs của TẤT CẢ variants trong tất cả groups
            groups.forEach(group => {
                // Lấy variant đang được chọn (variant đầu tiên)
                let selectedVariant = null;
                if (group.variantMap && group.variantMap.size > 0) {
                    const firstSize = Array.from(group.variantMap.keys())[0];
                    selectedVariant = group.variantMap.get(firstSize);
                } else if (group.defaultVariant) {
                    selectedVariant = group.defaultVariant;
                } else if (group.variants && group.variants.length > 0) {
                    selectedVariant = group.variants[0];
                }

                // Collect TẤT CẢ variants trong group
                const allVariants = [];

                // Lấy từ variantMap nếu có
                if (group.variantMap) {
                    group.variantMap.forEach(variant => {
                        if (variant && variant.productDetailId) {
                            allVariants.push(variant);
                        }
                    });
                }

                // Lấy từ colors nếu có
                if (group.colors) {
                    group.colors.forEach(colorGroup => {
                        if (colorGroup.variants) {
                            colorGroup.variants.forEach(variant => {
                                if (variant && variant.productDetailId) {
                                    allVariants.push(variant);
                                }
                            });
                        }
                    });
                }

                // Lấy từ variants nếu có
                if (group.variants) {
                    group.variants.forEach(variant => {
                        if (variant && variant.productDetailId) {
                            allVariants.push(variant);
                        }
                    });
                }

                // Thêm tất cả variants vào map (tránh trùng lặp)
                allVariants.forEach(variant => {
                    if (variant.productDetailId && !state.promotionCache.has(variant.productDetailId)) {
                        const isSelected = selectedVariant && selectedVariant.productDetailId === variant.productDetailId;
                        productDetailIds.set(variant.productDetailId, {
                            groupKey: group.key,
                            price: variant.price || 0,
                            isSelected: isSelected
                        });
                    }
                });
            });

            // Load promotions for ALL variants (mỗi variant chỉ load 1 lần)
            const promotionPromises = Array.from(productDetailIds.entries()).map(([productDetailId, info]) => {
                return getPromotionInfo(productDetailId).then(promo => {
                    if (promo) {
                        // Nếu là variant đang được chọn, update card ngay
                        if (info.isSelected) {
                            updateProductCardPromotion(info.groupKey, productDetailId, promo, info.price);
                        }
                        // Promotion đã được cache, sẽ tự động hiển thị khi user chọn variant này
                    }
                }).catch(err => console.error('Error loading promotion for', productDetailId, ':', err));
            });

            await Promise.all(promotionPromises);
        }

        function renderCart() {
            // Cập nhật số lượng sản phẩm trong giỏ hàng (badge)
            const totalItems = state.cart.reduce((sum, item) => sum + item.qty, 0);
            const cartBadge = document.getElementById('cartBadge');
            if (cartBadge) {
                cartBadge.textContent = totalItems;
                cartBadge.style.display = totalItems > 0 ? 'inline-block' : 'none';
            }

            // Cập nhật tiêu đề giỏ hàng
            const cartTitle = document.getElementById('cartTitle');
            if (cartTitle) {
                cartTitle.textContent = totalItems > 0
                    ? `Giỏ hàng (${totalItems} sản phẩm)`
                    : 'Giỏ hàng';
            }

            if (!state.cart.length) {
                DOM.cartBody.innerHTML = `
                    <tr class="text-center text-muted">
                        <td colspan="6" class="py-4">
                            <i class="bi bi-cart-x fs-3 d-block mb-2"></i>
                            Chưa có sản phẩm trong giỏ hàng
                            <br><small class="text-primary">Nhấn vào sản phẩm để thêm</small>
                        </td>
                    </tr>
                `;
                // Khóa nút thanh toán khi giỏ hàng rỗng
                if (DOM.btnConfirmPayment) {
                    DOM.btnConfirmPayment.disabled = true;
                    DOM.btnConfirmPayment.classList.add('disabled');
                }
                // Khóa nút "Đưa vào hóa đơn chờ" khi giỏ hàng rỗng
                if (DOM.btnHoldInvoice) {
                    DOM.btnHoldInvoice.disabled = true;
                    DOM.btnHoldInvoice.classList.add('disabled');
                    DOM.btnHoldInvoice.style.pointerEvents = 'none';
                    DOM.btnHoldInvoice.style.opacity = '0.6';
                    DOM.btnHoldInvoice.title = 'Giỏ hàng rỗng - không thể đưa vào hóa đơn chờ';
                }
                if (DOM.btnHoldInvoicePost) {
                    DOM.btnHoldInvoicePost.disabled = true;
                    DOM.btnHoldInvoicePost.classList.add('disabled');
                    DOM.btnHoldInvoicePost.style.pointerEvents = 'none';
                    DOM.btnHoldInvoicePost.style.opacity = '0.6';
                    DOM.btnHoldInvoicePost.title = 'Giỏ hàng rỗng - không thể đưa vào hóa đơn chờ';
                }

                // Ẩn voucher selector khi giỏ hàng rỗng
                const voucherWrapper = document.querySelector('.voucher-select-wrapper');
                if (voucherWrapper) {
                    voucherWrapper.style.display = 'none';
                }

                // Reset voucher selection
                if (DOM.voucherSelect) {
                    DOM.voucherSelect.value = '';
                    DOM.voucherSelect.innerHTML = '<option value="">-- Chọn voucher --</option>';
                }
                if (DOM.voucherHelper) {
                    DOM.voucherHelper.textContent = '';
                    DOM.voucherHelper.classList.remove('text-danger');
                }
                if (DOM.voucherDiscount) {
                    DOM.voucherDiscount.textContent = fmt(0);
                }
                state.selectedVoucher = null;
                state.voucherDiscount = 0;
                state.vouchers = []; // Clear vouchers khi giỏ hàng rỗng

                updateTotals();
                triggerAutoSave(); // Auto-save khi giỏ hàng rỗng
                return;
            }

            // Hiện lại voucher selector khi có sản phẩm
            const voucherWrapper = document.querySelector('.voucher-select-wrapper');
            if (voucherWrapper) {
                voucherWrapper.style.display = 'block';
                // Load voucher nếu chưa có và có sản phẩm trong giỏ hàng
                if (state.cart.length > 0 && state.vouchers.length === 0) {
                    const subTotal = state.cart.reduce((sum, item) => sum + item.price * item.qty, 0);
                    loadVouchers(subTotal);
                }
            }
            // Mở khóa nút thanh toán khi có sản phẩm
            if (DOM.btnConfirmPayment) {
                DOM.btnConfirmPayment.disabled = false;
                DOM.btnConfirmPayment.classList.remove('disabled');
            }
            // Mở khóa nút "Đưa vào hóa đơn chờ" khi có sản phẩm (nếu không phải tab completed pending)
            const isCompletedPendingTab = state.activeInvoiceId && state.activeInvoiceId.startsWith('completed-');
            if (!isCompletedPendingTab) {
                if (DOM.btnHoldInvoice) {
                    DOM.btnHoldInvoice.disabled = false;
                    DOM.btnHoldInvoice.classList.remove('disabled');
                    DOM.btnHoldInvoice.style.pointerEvents = '';
                    DOM.btnHoldInvoice.style.opacity = '';
                    DOM.btnHoldInvoice.title = '';
                }
                if (DOM.btnHoldInvoicePost) {
                    DOM.btnHoldInvoicePost.disabled = false;
                    DOM.btnHoldInvoicePost.classList.remove('disabled');
                    DOM.btnHoldInvoicePost.style.pointerEvents = '';
                    DOM.btnHoldInvoicePost.style.opacity = '';
                    DOM.btnHoldInvoicePost.title = '';
                }
            }
            DOM.cartBody.innerHTML = state.cart.map((item, index) => {
                const hasPromotion = item.originalPrice && item.originalPrice !== item.price;
                const promotionBadge = item.promotionInfo && item.promotionInfo.type === 'buy_x_get_y'
                    ? `<small class="text-success d-block"><i class="bi bi-gift"></i> Mua ${item.promotionInfo.value} tặng ${extractYFromDescription(item.promotionInfo.description || '')}</small>`
                    : '';

                return `
            <tr>
                <td>${index + 1}</td>
                <td>
                    <div class="fw-semibold">${item.productName}</div>
                    <div class="text-muted small">${item.colorName || '-'} • ${normalizeSizeLabel(item.sizeName)}</div>
                    ${promotionBadge}
                </td>
                <td class="text-center">
                    <div class="qty-controls">
                        <button class="btn-qty btn-qty-minus" type="button" data-decrease="${index}" title="Giảm số lượng">−</button>
                        <input type="number" class="qty-input" value="${item.qty}" min="1" max="${item.stock}" data-qty="${index}">
                        <button class="btn-qty btn-qty-plus" type="button" data-increase="${index}" title="Tăng số lượng">+</button>
                    </div>
                </td>
                <td class="text-end">
                    ${hasPromotion
                    ? `<div><strong>${fmt(item.price)}</strong><br><small class="text-muted text-decoration-line-through">${fmt(item.originalPrice)}</small></div>`
                    : `<strong>${fmt(item.price)}</strong>`}
                </td>
                <td class="text-end">${fmt(item.price * item.qty)}</td>
                <td class="text-center">
                    <button class="btn btn-sm btn-outline-danger" data-remove="${index}"><i class="bi bi-trash"></i></button>
                </td>
            </tr>
        `;
            }).join('');
            DOM.cartBody.querySelectorAll('[data-decrease]').forEach(btn => btn.addEventListener('click', () => changeQuantity(Number(btn.dataset.decrease), -1)));
            DOM.cartBody.querySelectorAll('[data-increase]').forEach(btn => btn.addEventListener('click', () => changeQuantity(Number(btn.dataset.increase), 1)));
            DOM.cartBody.querySelectorAll('[data-remove]').forEach(btn => btn.addEventListener('click', () => removeItem(Number(btn.dataset.remove))));
            DOM.cartBody.querySelectorAll('[data-qty]').forEach(input => input.addEventListener('change', e => setQuantity(Number(input.dataset.qty), Number(e.target.value))));
            updateTotals();
            triggerAutoSave(); // Auto-save khi có thay đổi giỏ hàng
        }

        function addToCart(product) {
            // VALIDATE: Phải có hóa đơn trước khi thêm sản phẩm
            if (!state.activeInvoiceId) {
                SafeToast.warning('Vui lòng tạo hóa đơn trước khi thêm sản phẩm!', 'Chưa có hóa đơn');
                return;
            }

            // ANTI-SPAM: Phát hiện spam click
            const spamKey = `addToCart-${product.productDetailId}`;
            if (antiSpam.detectSpam(spamKey, 5, 1000)) {
                return; // Từ chối nếu spam
            }

            // Kiểm tra sản phẩm hết hàng
            const stock = Number(product.quantity || 0);
            if (stock <= 0) {
                SafeToast.error('Sản phẩm đã hết hàng', 'Không thể thêm vào giỏ');
                return;
            }

            const existing = state.cart.find(item => item.productDetailId === product.productDetailId);
            if (existing) {
                if (existing.qty >= existing.stock) {
                    SafeToast.error('Số lượng trong kho không đủ', 'Vượt quá tồn kho');
                    return;
                }
                existing.qty += 1;
                renderCart();
            } else {
                // Lấy promotion info và tính giá sau promotion (async)
                getPromotionInfo(product.productDetailId).then(promotionInfo => {
                    const displayPrice = computeDiscountedPrice(Number(product.price || 0), promotionInfo);

                    state.cart.push({
                        productDetailId: product.productDetailId,
                        productName: product.productName,
                        colorName: product.colorName,
                        sizeName: normalizeSizeLabel(product.sizeName),
                        price: displayPrice.finalPrice,
                        originalPrice: displayPrice.originalPrice,
                        promotionInfo: promotionInfo,
                        stock: stock,
                        qty: 1
                    });
                    renderCart();
                }).catch(error => {
                    console.error('Error loading promotion:', error);
                    // Fallback: thêm vào giỏ với giá gốc nếu không load được promotion
                    state.cart.push({
                        productDetailId: product.productDetailId,
                        productName: product.productName,
                        colorName: product.colorName,
                        sizeName: normalizeSizeLabel(product.sizeName),
                        price: Number(product.price || 0),
                        originalPrice: Number(product.price || 0),
                        promotionInfo: null,
                        stock: stock,
                        qty: 1
                    });
                    renderCart();
                });
            }
        }

        // ===== PROMOTION FUNCTIONS =====
        async function getPromotionInfo(productDetailId) {
            // Kiểm tra cache trước
            if (state.promotionCache.has(productDetailId)) {
                return state.promotionCache.get(productDetailId);
            }

            try {
                const response = await fetch(`/pos/api/products/${productDetailId}/promotion`);
                if (response.ok) {
                    const promo = await response.json();
                    if (promo && promo.type) {
                        state.promotionCache.set(productDetailId, promo);
                        return promo;
                    }
                }
            } catch (error) {
                console.error('Error fetching promotion:', error);
            }

            return null;
        }

        function computeDiscountedPrice(originalPrice, promotionInfo) {
            if (!promotionInfo || !promotionInfo.type) {
                return { originalPrice, finalPrice: originalPrice, hasPromotion: false };
            }

            const type = promotionInfo.type.toLowerCase();
            const value = Number(promotionInfo.value || 0);

            if (type === 'percentage') {
                const discount = originalPrice * (value / 100);
                const finalPrice = originalPrice - discount;
                return { originalPrice, finalPrice: Math.max(0, finalPrice), hasPromotion: true, discount };
            } else if (type === 'fixed_amount') {
                const finalPrice = originalPrice - value;
                // Kiểm tra giá tối thiểu 100k
                if (finalPrice < 100000) {
                    return { originalPrice, finalPrice: originalPrice, hasPromotion: false };
                }
                return { originalPrice, finalPrice: Math.max(0, finalPrice), hasPromotion: true, discount: value };
            }
            // buy_x_get_y không thay đổi giá nhưng vẫn có promotion
            return { originalPrice, finalPrice: originalPrice, hasPromotion: true };
        }

        function getDisplayPrice(productDetailId, originalPrice) {
            if (!productDetailId || !originalPrice) {
                return { price: originalPrice || 0, originalPrice: originalPrice || 0, hasPromotion: false };
            }

            const promo = state.promotionCache.get(productDetailId);
            if (!promo) {
                return { price: originalPrice, originalPrice, hasPromotion: false };
            }
            return computeDiscountedPrice(originalPrice, promo);
        }

        // Function to update product card with promotion info after async load
        function updateProductCardPromotion(groupKey, productDetailId, promo, originalPrice) {
            const card = DOM.productList.querySelector(`[data-group="${groupKey}"]`);
            if (!card) return;

            // XÓA TẤT CẢ badges cũ trước khi thêm mới (đảm bảo chỉ có 1 badge)
            const titleElement = card.querySelector('.pos-product-title');
            if (titleElement) {
                // Tìm tất cả badges trong card (không chỉ sau titleElement)
                const allBadges = card.querySelectorAll('.badge');
                const badgesToRemove = [];

                allBadges.forEach(badge => {
                    // Chỉ xóa các badges promotion (có class bg-danger, bg-warning, bg-success)
                    // Không xóa stock badge (text-bg-success, text-bg-danger)
                    const classes = badge.classList;
                    if (classes.contains('bg-danger') ||
                        classes.contains('bg-warning') ||
                        classes.contains('bg-success') ||
                        classes.contains('bg-info')) {
                        // Kiểm tra xem có phải là stock badge không (có text "Còn" hoặc "Hết")
                        const text = badge.textContent || '';
                        if (!text.includes('Còn') && !text.includes('Hết')) {
                            badgesToRemove.push(badge);
                        }
                    }
                });

                // Xóa tất cả promotion badges tìm được
                badgesToRemove.forEach(badge => {
                    try {
                        badge.remove();
                    } catch (e) {
                        console.warn('Error removing badge:', e);
                    }
                });

                // Add new badge (chỉ 1 badge duy nhất)
                const badge = getPromotionBadgeHTML(productDetailId);
                if (badge) {
                    titleElement.insertAdjacentHTML('afterend', badge);
                }
            }

            // Update price display
            const priceElement = card.querySelector(`[data-price="${groupKey}"]`);
            if (priceElement) {
                const priceInfo = computeDiscountedPrice(originalPrice, promo);
                if (priceInfo.hasPromotion && promo.type !== 'buy_x_get_y') {
                    // For percentage and fixed_amount, show discounted price
                    priceElement.innerHTML = `<div><strong class="text-primary">${fmt(priceInfo.finalPrice)}</strong> <small class="text-muted text-decoration-line-through">${fmt(priceInfo.originalPrice)}</small></div>`;
                } else if (promo.type === 'buy_x_get_y') {
                    // For buy_x_get_y, keep original price but badge shows the promotion
                    priceElement.innerHTML = `<strong class="text-primary">${fmt(priceInfo.originalPrice)}</strong>`;
                } else {
                    priceElement.innerHTML = `<strong class="text-primary">${fmt(priceInfo.originalPrice)}</strong>`;
                }
            }
        }

        function getPromotionBadgeHTML(productDetailId) {
            if (!productDetailId) {
                return '';
            }

            const promo = state.promotionCache.get(productDetailId);
            if (!promo) {
                // Load async (không block rendering)
                getPromotionInfo(productDetailId).catch(err => console.error('Error loading promotion:', err));
                return '';
            }

            const type = promo.type?.toLowerCase();
            if (type === 'percentage') {
                return `<span class="badge bg-danger mb-1">Giảm ${promo.value}%</span>`;
            } else if (type === 'fixed_amount') {
                return `<span class="badge bg-danger mb-1">Giảm ${fmt(promo.value)}</span>`;
            } else if (type === 'buy_x_get_y') {
                const y = extractYFromDescription(promo.description || '');
                return `<span class="badge bg-warning text-dark mb-1">Mua ${promo.value} tặng ${y}</span>`;
            }
            return '';
        }

        function extractYFromDescription(description) {
            if (!description) return 1;
            const match = description.match(/(\d+)/);
            return match ? parseInt(match[1]) : 1;
        }

        function changeQuantity(index, delta) {
            // ANTI-SPAM: Throttle cho thay đổi số lượng
            if (!antiSpam.canExecute(`changeQty-${index}`, 200)) {
                return;
            }

            const item = state.cart[index];
            if (!item) return;
            const newQty = item.qty + delta;
            setQuantity(index, newQty);
        }

        function setQuantity(index, qty) {
            const item = state.cart[index];
            if (!item) return;
            if (!Number.isFinite(qty) || qty <= 0) {
                state.cart.splice(index, 1);
            } else if (qty > item.stock) {
                SafeToast.error('Số lượng trong kho không đủ', 'Vượt quá tồn kho');
                item.qty = item.stock;
            } else {
                item.qty = qty;
            }
            renderCart();
        }

        function removeItem(index) {
            state.cart.splice(index, 1);
            renderCart();
        }

        function describeVoucher(voucher) {
            const info = [];
            const type = (voucher.type || '').toLowerCase();
            if (type === 'percentage') {
                const percent = Number(voucher.discountValue || 0);
                if (percent > 0) {
                    info.push(`${percent}%`);
                }
                const cap = Number(voucher.maxDiscount || 0);
                if (cap > 0) {
                    info.push(`tối đa ${fmt(cap)}`);
                }
            } else {
                const amount = Number(voucher.discountValue || 0);
                if (amount > 0) {
                    info.push(`giảm ${fmt(amount)}`);
                }
            }
            const min = Number(voucher.minOrder || 0);
            if (min > 0) {
                info.push(`ĐH tối thiểu ${fmt(min)}`);
            }
            const base = [voucher.code, voucher.name].filter(Boolean).join(' - ') || 'Voucher áp dụng';
            return info.length ? `${base} (${info.join(', ')})` : base;
        }

        function computeVoucherDiscount(subTotal) {
            if (!state.selectedVoucher) {
                DOM.voucherHelper.textContent = 'Chưa chọn voucher';
                DOM.voucherHelper.classList.remove('text-danger');
                return 0;
            }
            const voucher = state.selectedVoucher;
            const minOrder = Number(voucher.minOrder || 0);
            if (minOrder > 0 && subTotal < minOrder) {
                DOM.voucherHelper.textContent = `Cần tối thiểu ${fmt(minOrder)} để áp dụng`;
                DOM.voucherHelper.classList.add('text-danger');
                return 0;
            }
            const discount = calculateVoucherDiscount(voucher, subTotal);
            DOM.voucherHelper.textContent = describeVoucher(voucher);
            DOM.voucherHelper.classList.remove('text-danger');
            return discount;
        }

        function updateTotals() {
            const subTotal = state.cart.reduce((sum, item) => sum + item.price * item.qty, 0);
            const discount = computeVoucherDiscount(subTotal);
            state.voucherDiscount = discount;
            DOM.voucherDiscount.textContent = fmt(discount);

            // Delivery removed - shipping always 0
            const shipping = 0;
            // DOM.shippingFee element đã bị xóa - không cần update

            const total = Math.max(subTotal - discount + shipping, 0);
            const amount = Math.max(Number((DOM.amountReceived.value || '0').replace(/,/g, '')), 0);
            const change = Math.max(amount - total, 0);

            DOM.subTotal.textContent = fmt(subTotal);
            DOM.grandTotal.textContent = fmt(total);
            DOM.changeAmount.textContent = fmt(change);

            // Chỉ reload vouchers khi có sản phẩm trong giỏ hàng
            if (state.cart.length > 0) {
                // Reload vouchers khi tổng tiền thay đổi để lọc voucher theo điều kiện tối thiểu
                // Chỉ reload nếu subTotal thay đổi (so với lần trước)
                if (state.lastSubTotal !== subTotal) {
                    state.lastSubTotal = subTotal;
                    reloadVouchersForTotal(subTotal);
                }
            } else {
                // Khi giỏ hàng rỗng, không load voucher
                state.lastSubTotal = null;
            }

            triggerAutoSave(); // Auto-save khi tổng tiền thay đổi
        }

        async function loadVouchers(totalAmount = null) {
            // Chỉ load voucher khi có sản phẩm trong giỏ hàng
            if (state.cart.length === 0) {
                state.vouchers = [];
                if (DOM.voucherSelect) {
                    DOM.voucherSelect.innerHTML = '<option value="">-- Chọn voucher --</option>';
                }
                return state.vouchers;
            }

            try {
                // Gửi totalAmount trong query parameter nếu có
                let url = '/pos/api/vouchers';
                if (totalAmount != null && totalAmount > 0) {
                    url += '?totalAmount=' + encodeURIComponent(totalAmount);
                }
                const res = await fetch(url);
                if (!res.ok) throw new Error();
                const data = await res.json();
                state.vouchers = Array.isArray(data) ? data : [];
                console.log('📋 Loaded vouchers:', state.vouchers.length, state.vouchers, 'for totalAmount:', totalAmount);
                renderVoucherOptions();
            } catch (err) {
                console.error('❌ Error loading vouchers:', err);
                state.vouchers = [];
                DOM.voucherSelect.innerHTML = '<option value="">Không khả dụng</option>';
            }
            // Chỉ reset voucher selection khi load lần đầu (totalAmount = null)
            if (totalAmount == null) {
                DOM.voucherSelect.value = '';
                DOM.voucherHelper.textContent = 'Chưa chọn voucher';
                DOM.voucherHelper.classList.remove('text-danger');
                state.selectedVoucher = null;
                state.voucherDiscount = 0;
                DOM.voucherDiscount.textContent = fmt(0);
                updateTotals();
            } else {
                // Khi reload với totalAmount, giữ nguyên voucher đã chọn nếu còn hợp lệ
                // Nếu voucher đã chọn không còn trong danh sách (bị lọc ra), reset selection
                if (state.selectedVoucher) {
                    const stillAvailable = state.vouchers.some(v => v.voucherId === state.selectedVoucher.voucherId);
                    if (!stillAvailable) {
                        // Voucher đã chọn không còn khả dụng, reset
                        DOM.voucherSelect.value = '';
                        DOM.voucherHelper.textContent = 'Voucher đã chọn không còn khả dụng';
                        DOM.voucherHelper.classList.add('text-danger');
                        state.selectedVoucher = null;
                        state.voucherDiscount = 0;
                        DOM.voucherDiscount.textContent = fmt(0);
                        // Không gọi updateTotals() ở đây để tránh vòng lặp vô hạn
                        // updateTotals() sẽ được gọi tự động từ nơi gọi reloadVouchersForTotal()
                    }
                    // Nếu voucher vẫn còn khả dụng, không cần làm gì cả
                    // updateTotals() sẽ được gọi tự động từ nơi gọi reloadVouchersForTotal()
                }
            }
            return state.vouchers;
        }

        // Function để reload vouchers khi tổng tiền thay đổi
        let voucherReloadTimeout = null;
        async function reloadVouchersForTotal(totalAmount) {
            // Debounce để tránh gọi quá nhiều request
            if (voucherReloadTimeout) {
                clearTimeout(voucherReloadTimeout);
            }
            voucherReloadTimeout = setTimeout(async () => {
                await loadVouchers(totalAmount);
            }, 300); // Đợi 300ms sau khi tổng tiền thay đổi
        }

        async function searchCustomers(keyword) {
            if (!keyword || !keyword.trim()) {
                DOM.customerResultBody.innerHTML = '<tr class="text-center text-muted"><td colspan="5">Nhập từ khóa để tìm khách hàng</td></tr>';
                return;
            }
            DOM.customerResultBody.innerHTML = '<tr class="text-center text-muted"><td colspan="5">Đang tìm...</td></tr>';
            try {
                const res = await fetch(`/pos/api/customers?kw=${encodeURIComponent(keyword)}`);
                if (!res.ok) throw new Error();
                const data = await res.json();

                // Loại bỏ "Khách lẻ" khỏi kết quả tìm kiếm
                const filteredData = data.filter(c => c.customerName !== 'Khách lẻ');

                if (!filteredData.length) {
                    DOM.customerResultBody.innerHTML = '<tr class="text-center text-muted"><td colspan="5">Không tìm thấy khách hàng</td></tr>';
                    return;
                }
                DOM.customerResultBody.innerHTML = filteredData.map((c, idx) => {
                    const active = (c.status || '').toLowerCase() === 'active';
                    // Truncate địa chỉ dài - tối đa 30 ký tự
                    const address = c.fullAddress || '-';
                    const truncatedAddress = address.length > 30
                        ? address.substring(0, 30) + '...'
                        : address;
                    // Badge trạng thái
                    const statusBadge = active
                        ? '<span class="badge bg-success">Hoạt động</span>'
                        : '<span class="badge bg-secondary">Ngưng</span>';
                    // Style cho hàng không hoạt động
                    const rowStyle = active
                        ? 'cursor: pointer;'
                        : 'cursor: not-allowed; opacity: 0.5;';
                    const rowClass = active ? 'customer-row' : 'customer-row disabled-row';
                    // Dùng customerCode làm unique identifier vì customerId có thể null với Users
                    return `<tr data-customer="${c.customerCode}" data-active="${active}" style="${rowStyle}" class="${rowClass}">
                    <td>${idx + 1}</td>
                    <td>${c.customerName}</td>
                    <td>${c.phoneNumber || '-'}</td>
                    <td style="max-width: 150px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;" title="${address}">${truncatedAddress}</td>
                    <td>${statusBadge}</td>
                </tr>`;
                }).join('');

                // Click vào hàng để chọn khách hàng (chỉ khách hàng active)
                DOM.customerResultBody.querySelectorAll('[data-customer]').forEach(row => {
                    const isActive = row.dataset.active === 'true';

                    row.addEventListener('click', () => {
                        if (!isActive) {
                            SafeToast.warning('Khách hàng này đã ngưng hoạt động!', 'Không thể chọn');
                            return;
                        }
                        const chosen = filteredData.find(item => item.customerCode === row.dataset.customer);
                        if (chosen) {
                            selectCustomer(chosen);
                            // Highlight hàng được chọn
                            DOM.customerResultBody.querySelectorAll('tr').forEach(r => r.classList.remove('table-primary'));
                            row.classList.add('table-primary');
                            SafeToast.success(`Đã chọn: ${chosen.customerName}`, 'Khách hàng');
                        }
                    });
                    // Hover effect (chỉ cho khách hàng active)
                    if (isActive) {
                        row.addEventListener('mouseenter', () => row.classList.add('table-active'));
                        row.addEventListener('mouseleave', () => {
                            if (!row.classList.contains('table-primary')) {
                                row.classList.remove('table-active');
                            }
                        });
                    }
                });
            } catch (err) {
                DOM.customerResultBody.innerHTML = '<tr class="text-center text-danger"><td colspan="5">Không thể tải dữ liệu khách hàng</td></tr>';
            }
        }

        function selectCustomer(customer) {
            state.selectedCustomer = customer;
            DOM.selectedCustomerId.value = customer.customerId;
            DOM.selectedCustomerInfo.style.display = 'block';
            DOM.selectedCustomerInfo.innerHTML = `
            <div class="d-flex justify-content-between align-items-start">
                <div>
                    <strong>${customer.customerName}</strong><br>
                    <span class="text-muted">${customer.phoneNumber || 'Chưa có SĐT'}</span><br>
                    <small>${customer.fullAddress || 'Chưa có địa chỉ'}</small>
                </div>
                <button type="button" class="btn btn-sm btn-outline-danger" id="btnDeselectCustomer" title="Bỏ chọn khách hàng">
                    <i class="bi bi-x-lg"></i>
                </button>
            </div>
        `;
            // Gắn event cho nút bỏ chọn
            const btnDeselect = document.getElementById('btnDeselectCustomer');
            if (btnDeselect) {
                btnDeselect.addEventListener('click', deselectCustomer);
            }
        }

        function deselectCustomer() {
            state.selectedCustomer = null;
            DOM.selectedCustomerId.value = '';
            DOM.selectedCustomerInfo.style.display = 'none';
            DOM.selectedCustomerInfo.innerHTML = '';
            // Bỏ highlight hàng đã chọn trong bảng
            DOM.customerResultBody.querySelectorAll('tr').forEach(r => r.classList.remove('table-primary'));
            SafeToast.info('Đã bỏ chọn khách hàng', 'Khách hàng');
        }

        function gatherCheckoutPayload(cartBackup = null) {
            // Sử dụng cartBackup nếu có, nếu không thì dùng state.cart
            const cart = cartBackup || state.cart;

            if (!cart.length) {
                SafeToast.warning('Giỏ hàng đang trống');
                return null;
            }

            let paymentMethod = 'cash';
            if (DOM.paymentBank.checked) {
                paymentMethod = 'bank_transfer';
            }

            const delivery = false; // Delivery feature removed
            const payload = {
                note: DOM.orderNote.value || '',
                paymentMethod,
                amountReceived: Number((DOM.amountReceived.value || '0').replace(/,/g, '')),
                delivery: delivery,
                shippingFee: delivery ? (state.shippingFee || defaultShipFee) : 0,
                voucherId: state.selectedVoucher ? state.selectedVoucher.voucherId : null,
                items: cart.map(item => ({
                    productDetailId: item.productDetailId,
                    quantity: item.qty,
                    unitPrice: item.price
                }))
            };

            // Kiểm tra tiền khách đưa có đủ không (cho cả tiền mặt và chuyển khoản)
            const amountReceived = Number((DOM.amountReceived.value || '0').replace(/,/g, ''));
            const grandTotal = computeGrandTotal();

            if (amountReceived < grandTotal) {
                const shortage = grandTotal - amountReceived;
                const paymentLabel = paymentMethod === 'cash' ? 'Thanh toán tiền mặt' : 'Thanh toán chuyển khoản';
                SafeToast.warning(`Khách đưa thiếu ${fmt(shortage)}!`, paymentLabel);
                return null;
            }

            // Xác định khách hàng dựa trên radio button được chọn
            if (DOM.customerNew.checked) {
                // Trường hợp tạo khách hàng mới
                if (!DOM.customerName.value.trim()) {
                    SafeToast.warning('Vui lòng nhập tên khách hàng mới.');
                    return null;
                }
                payload.newCustomer = {
                    name: DOM.customerName.value.trim(),
                    phone: DOM.customerPhone.value.trim() || null,
                    email: DOM.customerEmail.value.trim() || null,
                    address: DOM.customerAddress.value.trim() || null
                };
                payload.customerDisplayName = payload.newCustomer.name;
                // Chỉ lưu phone nếu có giá trị thực sự
                payload.customerDisplayPhone = payload.newCustomer.phone && payload.newCustomer.phone.trim()
                    ? payload.newCustomer.phone.trim()
                    : null;
            } else if (state.selectedCustomer) {
                // Trường hợp chọn khách hàng có sẵn
                // Hỗ trợ cả customerId và customerCode (tùy thuộc vào API trả về)
                const custId = state.selectedCustomer.customerId || state.selectedCustomer.customerCode;
                const custName = state.selectedCustomer.customerName || state.selectedCustomer.name;
                const custPhone = state.selectedCustomer.phoneNumber || state.selectedCustomer.phone;

                if (custId) {
                    payload.customerId = custId;
                }
                payload.customerDisplayName = custName || 'Khách hàng';
                // Chỉ lưu phone nếu có giá trị thực sự
                payload.customerDisplayPhone = custPhone && custPhone.trim()
                    ? custPhone.trim()
                    : null;

                console.log('📋 Selected customer:', { custId, custName, custPhone, selectedCustomer: state.selectedCustomer });
            } else {
                // Trường hợp không chọn khách hàng (Khách lẻ)
                payload.customerDisplayName = 'Khách lẻ';
                payload.customerDisplayPhone = null;
            }

            if (delivery) {
                // Delivery đã bị xóa - giữ payload.deliveryInfo null
                payload.deliveryInfo = {
                    recipientName: payload.customerDisplayName || 'Khách hàng',
                    recipientPhone: payload.customerDisplayPhone || '',
                    recipientEmail: '',
                    recipientAddress: ''
                };
            }

            // Add draft ID if current invoice is from a draft
            if (state.activeInvoiceId) {
                payload.draftId = state.activeInvoiceId;
            }

            return payload;
        }

        async function checkout(cartBackup = null) {
            console.log('🚀 CHECKOUT CALLED - Starting checkout process');

            const payload = gatherCheckoutPayload(cartBackup);
            if (!payload) {
                // Nếu có lỗi, restore lại giỏ hàng
                if (cartBackup) {
                    state.cart = cartBackup;
                    renderCart();
                }
                return;
            }

            // Kiểm tra tiền khách đưa
            const paymentMethod = payload.paymentMethod;
            const amountReceived = Number((DOM.amountReceived.value || '0').replace(/,/g, ''));
            const subTotal = state.cart.reduce((sum, item) => sum + item.price * item.qty, 0);
            const discount = state.voucherDiscount || 0;
            const shipping = false ? state.shippingFee : 0;
            const totalAmount = Math.max(subTotal - discount + shipping, 0);

            // Bắt buộc phải điền tiền khách đưa
            if (amountReceived <= 0) {
                SafeToast.warning('Vui lòng nhập số tiền khách đưa! (Bắt buộc)');
                DOM.amountReceived.focus();
                DOM.amountReceived.style.borderColor = '#dc3545';
                setTimeout(() => {
                    DOM.amountReceived.style.borderColor = '';
                }, 2000);
                // Restore giỏ hàng nếu validation thất bại
                if (cartBackup) {
                    state.cart = cartBackup;
                    renderCart();
                }
                return;
            }

            // Kiểm tra nếu tiền khách không đủ
            if (amountReceived < totalAmount) {
                const paymentLabel = paymentMethod === 'cash' ? 'tiền mặt' : 'chuyển khoản';
                const confirmProceed = confirm(
                    `⚠️ Tiền khách đưa (${fmt(amountReceived)}) ít hơn tổng tiền (${fmt(totalAmount)}).\n\n` +
                    `Còn thiếu: ${fmt(totalAmount - amountReceived)}\n\n` +
                    `Phương thức: ${paymentLabel}\n\n` +
                    `Bạn có chắc chắn muốn tiếp tục thanh toán?`
                );
                if (!confirmProceed) {
                    DOM.amountReceived.focus();
                    DOM.amountReceived.style.borderColor = '#ffc107';
                    setTimeout(() => {
                        DOM.amountReceived.style.borderColor = '';
                    }, 2000);
                    // Restore giỏ hàng nếu người dùng hủy
                    if (cartBackup) {
                        state.cart = cartBackup;
                        renderCart();
                    }
                    return;
                }
            }

            try {
                let res;
                let invoice;

                // Kiểm tra nếu đang chỉnh sửa hóa đơn pending
                if (state.editingInvoiceId) {
                    console.log('📝 Cập nhật hóa đơn đang chỉnh sửa:', state.editingInvoiceId);
                    res = await fetch(`/pos/api/invoices/${state.editingInvoiceId}/update`, {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify(payload)
                    });

                    if (!res.ok) {
                        const text = await res.text();
                        throw new Error(text || 'Cập nhật hóa đơn thất bại');
                    }

                    const result = await res.json();
                    if (!result.success) {
                        throw new Error(result.message || 'Cập nhật hóa đơn thất bại');
                    }

                    // Tạo invoice object từ kết quả update
                    invoice = {
                        invoiceId: state.editingInvoiceId,
                        invoiceCode: result.invoiceCode || state.editingInvoiceCode,
                        totalAmount: result.totalAmount,
                        lineTotal: result.lineTotal,
                        voucherDiscount: result.voucherDiscount,
                        shippingFee: result.shippingFee,
                        qrCodeUrl: result.qrCodeUrl,
                        paymentMethod: payload.paymentMethod,
                        voucherId: result.voucherId,
                        voucherCode: result.voucherCode,
                        items: payload.items,
                        createdAt: new Date().toISOString()
                    };

                    // Xóa trạng thái chỉnh sửa và ẩn banner
                    state.editingInvoiceId = null;
                    state.editingInvoiceCode = null;
                    hideEditingBanner();

                    SafeToast.success('Đã cập nhật hóa đơn thành công!', 'Cập nhật hóa đơn');

                } else {
                    // Checkout mới bình thường
                    res = await fetch('/pos/api/checkout', {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify(payload)
                    });
                    if (!res.ok) {
                        const text = await res.text();
                        throw new Error(text || 'Thanh toán thất bại');
                    }
                    invoice = await res.json();
                }

                console.log('🔍 CHECKOUT RESPONSE:', JSON.stringify(invoice, null, 2));
                console.log('🔍 CHECKOUT PAYLOAD:', JSON.stringify(payload, null, 2));
                console.log('🔍 QR CODE URL:', invoice.qrCodeUrl);
                console.log('🔍 PAYMENT METHOD:', invoice.paymentMethod);
                state.lastInvoice = invoice;
                state.lastPayload = payload;
                updateUiAfterCheckout(invoice, payload);
            } catch (err) {
                SafeToast.error(err.message || 'Thanh toán thất bại');
                // Restore lại giỏ hàng nếu thanh toán thất bại
                if (cartBackup) {
                    state.cart = cartBackup;
                    renderCart();
                }
            }
        }

        /**
         * Cập nhật số lượng sản phẩm sau khi checkout
         * QUAN TRỌNG: SQL Trigger đã trừ kho trên database
         * Hàm này chỉ LOAD LẠI dữ liệu từ server để hiển thị số lượng mới
         * KHÔNG TRỪ THÊM trên frontend để tránh trừ 2 lần
         */
        async function updateProductQuantitiesAfterCheckout(purchasedItems) {
            if (!purchasedItems || !purchasedItems.length) {
                console.warn('⚠️ updateProductQuantitiesAfterCheckout: No items to update');
                return;
            }

            console.log('📦 [RELOAD FROM SERVER] Cập nhật hiển thị số lượng sau checkout');
            console.log('📦 Items purchased:', purchasedItems.map(i => `${i.productDetailId} x${i.quantity}`));

            // Lưu lại keyword tìm kiếm hiện tại
            const currentKeyword = DOM.search ? DOM.search.value : '';

            // Load lại sản phẩm từ server (đã có số lượng mới sau khi Trigger trừ kho)
            await loadProducts(currentKeyword);

            console.log('✅ Product list reloaded from server with updated quantities!');
        }

        /**
         * Cập nhật badge tồn kho cho một sản phẩm cụ thể trên UI
         */
        function updateStockBadgeForProduct(productDetailId) {
            // Tìm variant trong cache
            const variant = state.productCache.get(productDetailId);
            if (!variant) return;

            // Tìm card sản phẩm chứa variant này
            const cards = DOM.productList.querySelectorAll('.product-card');
            cards.forEach(card => {
                const groupKey = card.dataset.group;
                const sizeSelect = card.querySelector('.product-size');
                const colorSelect = card.querySelector('.product-color');

                if (sizeSelect && colorSelect) {
                    const currentVariant = getVariantForGroupWithColor(groupKey, colorSelect.value, sizeSelect.value);
                    if (currentVariant && currentVariant.productDetailId === productDetailId) {
                        // Cập nhật badge
                        const stockBadge = card.querySelector('[data-stock]');
                        if (stockBadge) {
                            const newQty = variant.quantity || 0;
                            if (newQty > 0) {
                                stockBadge.className = 'badge text-bg-success badge-pill';
                                stockBadge.textContent = `Còn ${newQty}`;
                            } else {
                                stockBadge.className = 'badge text-bg-danger badge-pill';
                                stockBadge.textContent = 'Hết hàng';
                            }
                        }
                    }
                }
            });
        }

        /**
         * Lấy variant theo groupKey, colorName và sizeName
         */
        function getVariantForGroupWithColor(groupKey, colorName, sizeName) {
            const group = state.groupedProducts.find(g => g.key === groupKey);
            if (!group) return null;

            if (group.colors && group.colors.has(colorName)) {
                const colorGroup = group.colors.get(colorName);
                return colorGroup.variantMap.get(sizeName) || null;
            }

            return group.variantMap?.get(sizeName) || null;
        }

        function updateUiAfterCheckout(invoice, payload) {
            // 🔄 CẬP NHẬT SỐ LƯỢNG SẢN PHẨM REALTIME (KHÔNG CẦN LOAD LẠI TRANG)
            // Sử dụng invoice.items từ response server (chứa productDetailId chính xác)
            // Fallback về payload.items nếu invoice.items không có
            const itemsToUpdate = (invoice && invoice.items) ? invoice.items : (payload && payload.items);
            console.log('🔍 Items to update quantities:', itemsToUpdate);
            console.log('🔍 Invoice items:', invoice?.items);
            console.log('🔍 Payload items:', payload?.items);

            if (itemsToUpdate && itemsToUpdate.length > 0) {
                updateProductQuantitiesAfterCheckout(itemsToUpdate);
            } else {
                console.warn('⚠️ No items found to update quantities!');
            }

            // Xóa giỏ hàng chỉ khi thanh toán thành công
            state.cart = [];
            renderCart();

            // XÓA draft hiện tại khỏi danh sách drafts vì đã thanh toán thành công
            if (state.activeInvoiceId && !state.activeInvoiceId.startsWith('completed-')) {
                const draftIndex = state.invoiceDrafts.findIndex(d => d.id === state.activeInvoiceId);
                if (draftIndex >= 0) {
                    state.invoiceDrafts.splice(draftIndex, 1);
                    console.log('🗑️ Đã xóa draft đã thanh toán khỏi danh sách drafts');
                }
            }

            // Lưu lại vào LocalStorage (không bao gồm draft đã thanh toán)
            triggerAutoSave();

            renderReceipt(invoice, payload);
            updateDeliveryBoard(invoice, payload);

            // Kiểm tra state in hóa đơn và in nếu được chọn (cho cả tiền mặt - chuyển khoản xử lý riêng)
            const shouldPrint = state.shouldPrintInvoice;
            const isCashPayment = invoice.paymentMethod === 'cash';

            if (shouldPrint && isCashPayment) {
                // Delay một chút để đảm bảo receipt đã được render
                setTimeout(() => {
                    printInvoice();
                    // Reset state sau khi in xong
                    state.shouldPrintInvoice = false;
                }, 500);
            }

            // Kiểm tra theo cả invoice.paymentMethod và payload.paymentMethod
            const isBankTransfer = invoice.paymentMethod === 'bank_transfer' || payload.paymentMethod === 'bank_transfer';

            // XÓA tab hóa đơn sau khi thanh toán (cả tiền mặt và chuyển khoản)
            // Với chuyển khoản: tab sẽ bị xóa ngay, QR modal sẽ hiển thị riêng
            state.activeInvoiceId = null;
            state.activeInvoiceLabel = '';

            updateInvoiceTabs();

            console.log('🔍 Payment success check:', {
                paymentMethod: payload.paymentMethod
            });

            // Hiển thị popup thanh toán thành công CHỈ KHI thanh toán tiền mặt
            if (isCashPayment) {
                // Hiển thị popup thanh toán thành công ngay lập tức
                const invoiceCode = invoice.invoiceCode || `HD${invoice.invoiceId}`;
                setTimeout(() => {
                    showPaymentSuccessPopup(invoiceCode, invoice.paymentMethod);
                }, 50);
            }

            // Hiển thị QR code popup ngay khi chọn bank transfer
            console.log('🔍 Payment method check:', {
                invoicePaymentMethod: invoice.paymentMethod,
                payloadPaymentMethod: payload.paymentMethod,
                qrCodeUrl: invoice.qrCodeUrl
            });

            if (isBankTransfer) {
                // QR code sẽ được hiển thị trong applyBankTransferArtifacts
                // Nếu có qrCodeUrl, hiển thị modal popup
                if (invoice.qrCodeUrl) {
                    console.log('✅ Showing QR modal for bank_transfer:', invoice);
                    setTimeout(() => {
                        showQRModalFromInvoice(invoice);

                        // Subscribe để nhận thông báo thanh toán real-time
                        subscribeToPaymentNotification(invoice.invoiceCode);
                    }, 800);
                } else {
                    console.warn('⚠️ No qrCodeUrl in invoice response for bank_transfer');
                    console.warn('Invoice object:', invoice);
                }
            }

            // Lưu activeInvoiceId để có thể xóa draft sau khi xác nhận thanh toán
            if (state.activeInvoiceId) {
                invoice.pendingDraftId = state.activeInvoiceId;
            }

            // Giỏ hàng đã được clear ở đầu hàm updateUiAfterCheckout() sau khi thanh toán thành công
            applyBankTransferArtifacts(invoice);
        }

        // CẢI TIẾN: Hàm in hóa đơn PDF
        function printInvoice() {
            if (!state.lastInvoice || !state.lastPayload) {
                alert('Không có hóa đơn để in');
                return;
            }

            // Hiển thị receipt trước khi in
            DOM.receipt.style.display = 'block';

            // Trigger print dialog
            setTimeout(() => {
                window.print();
            }, 100);
        }

        // Event sau khi in xong
        window.addEventListener('afterprint', () => {
            DOM.receipt.style.display = 'none';
        });

        function renderReceipt(invoice, payload) {
            if (DOM.receipt) DOM.receipt.style.display = 'block';
            if (DOM.rcptCode) DOM.rcptCode.textContent = invoice.invoiceCode;
            if (DOM.rcptTime) DOM.rcptTime.textContent = new Date(invoice.createdAt).toLocaleString('vi-VN');
            const customerName = payload.customerDisplayName || 'Khách lẻ';
            const customerPhone = payload.customerDisplayPhone || '';
            if (DOM.rcptCustomer) DOM.rcptCustomer.textContent = customerName;
            // Hiển thị số điện thoại riêng dòng nếu có
            if (customerPhone) {
                if (DOM.rcptPhoneRow) DOM.rcptPhoneRow.style.display = 'flex';
                if (DOM.rcptPhone) DOM.rcptPhone.textContent = customerPhone;
            } else {
                if (DOM.rcptPhoneRow) DOM.rcptPhoneRow.style.display = 'none';
            }
            if (DOM.rcptBody) {
                DOM.rcptBody.innerHTML = invoice.items.map(item => {
                    const color = item.color || '-';
                    const size = normalizeSizeLabel(item.size);
                    return `<div class="d-flex justify-content-between"><span>${item.productName} (${color} - ${size}) x${item.quantity}</span><span>${fmt(item.lineTotal)}</span></div>`;
                }).join('');
            }
            if (DOM.rcptSubtotal) DOM.rcptSubtotal.textContent = fmt(invoice.lineTotal);
            const voucherValue = Number(invoice.voucherDiscount || 0);
            if (voucherValue > 0 || invoice.voucherCode) {
                if (DOM.rcptVoucherValueRow) DOM.rcptVoucherValueRow.style.display = 'flex';
                if (DOM.rcptVoucherValue) DOM.rcptVoucherValue.textContent = fmt(voucherValue);
                if (DOM.rcptVoucher) DOM.rcptVoucher.textContent = invoice.voucherCode || 'Không';
            } else {
                if (DOM.rcptVoucherValueRow) DOM.rcptVoucherValueRow.style.display = 'none';
                if (DOM.rcptVoucherValue) DOM.rcptVoucherValue.textContent = fmt(0);
                if (DOM.rcptVoucher) DOM.rcptVoucher.textContent = 'Không';
            }
            if (DOM.rcptShip) DOM.rcptShip.textContent = fmt(invoice.shippingFee || 0);
            if (DOM.rcptTotal) DOM.rcptTotal.textContent = fmt(invoice.totalAmount);

            // Xử lý hiển thị hình thức thanh toán
            if (DOM.rcptPaymentMethodRow) DOM.rcptPaymentMethodRow.style.display = 'flex';
            if (DOM.rcptCashRow) DOM.rcptCashRow.style.display = 'none';
            if (DOM.rcptBankRow) DOM.rcptBankRow.style.display = 'none';

            let paymentMethodText = 'Tiền mặt';
            if (payload.paymentMethod === 'cash') {
                paymentMethodText = 'Tiền mặt';
            } else if (payload.paymentMethod === 'bank_transfer' || payload.paymentMethod === 'bank') {
                paymentMethodText = 'Chuyển khoản';
            } else if (payload.paymentMethod === 'qr') {
                paymentMethodText = 'QR Code';
            }
            if (DOM.rcptPaymentMethod) DOM.rcptPaymentMethod.textContent = paymentMethodText;
            if (DOM.rcptReceived) DOM.rcptReceived.textContent = fmt(invoice.amountReceived);

            if (DOM.rcptChange) DOM.rcptChange.textContent = fmt(invoice.changeAmount);

            // Ẩn receipt sau khi render (sẽ hiện khi in)
            setTimeout(() => {
                if (DOM.receipt) DOM.receipt.style.display = 'none';
            }, 100);
        }

        function updateDeliveryBoard(invoice, payload) {
            // Delivery đã bị xóa - function này không còn được sử dụng
        }

        function applyBankTransferArtifacts(invoice) {
            // Hiển thị payment confirmation status
            if (invoice && invoice.paymentMethod && DOM.paymentConfirmationStatus) {
                DOM.paymentConfirmationStatus.style.display = 'block';

                // Với thanh toán tiền mặt, hiển thị thông báo thành công ngay lập tức (không cần gọi API)
                if (invoice.paymentMethod === 'cash') {
                    DOM.paymentConfirmationStatus.className = 'alert alert-success mt-2 py-2 px-3 small';
                    DOM.paymentConfirmationStatus.innerHTML = '<i class="bi bi-check-circle me-1"></i>Đơn hàng đã được thanh toán thành công bằng tiền mặt';

                } else if (invoice.paymentMethod === 'bank_transfer') {
                    // Chuyển khoản thuần túy - đang chờ xác nhận
                    DOM.paymentConfirmationStatus.className = 'alert alert-warning mt-2 py-2 px-3 small';
                    DOM.paymentConfirmationStatus.innerHTML = '<i class="bi bi-info-circle me-1"></i>Đang chờ xác nhận thanh toán chuyển khoản';

                } else {
                    // Phương thức khác
                    DOM.paymentConfirmationStatus.className = 'alert alert-info mt-2 py-2 px-3 small';
                    DOM.paymentConfirmationStatus.innerHTML = '<i class="bi bi-info-circle me-1"></i>Đơn hàng đã được xử lý';
                }
            }

            // Hiển thị QR code cho bank_transfer
            const shouldShowQR = invoice && invoice.paymentMethod === 'bank_transfer';

            if (!shouldShowQR) {
                if (DOM.bankQrWrapper) DOM.bankQrWrapper.style.display = 'none';
                if (DOM.bankQrLink) {
                    DOM.bankQrLink.style.display = 'none';
                    DOM.bankQrLink.href = '#';
                }
                return;
            }

            // Hiển thị QR code từ Sepay hoặc VNPay
            let imageSrc = '';
            if (invoice.bankTransferQrImage) {
                imageSrc = `data:image/png;base64,${invoice.bankTransferQrImage}`;
            } else if (invoice.bankTransferQrUrl || invoice.qrCodeUrl) {
                imageSrc = invoice.bankTransferQrUrl || invoice.qrCodeUrl;
            }

            if (imageSrc && DOM.bankQrWrapper && DOM.bankQrImage) {
                DOM.bankQrWrapper.style.display = 'block';
                DOM.bankQrImage.src = imageSrc;
            } else {
                if (DOM.bankQrWrapper) DOM.bankQrWrapper.style.display = 'none';
            }

            // Ẩn link thanh toán (không dùng VNPay nữa)
            if (DOM.bankQrLink) {
                DOM.bankQrLink.style.display = 'none';
                DOM.bankQrLink.href = '#';
            }
        }


        function captureDraft() {
            const id = state.activeInvoiceId || `draft-${Date.now()}`;
            const label = state.activeInvoiceLabel || 'Hóa đơn tạm';
            const cart = state.cart.map(item => ({ ...item }));
            const subTotal = cart.reduce((sum, item) => sum + Number(item.price || 0) * Number(item.qty || 0), 0);
            const selectedVoucher = state.selectedVoucher ? { ...state.selectedVoucher } : null;
            const voucherDiscount = selectedVoucher ? calculateVoucherDiscount(selectedVoucher, subTotal) : 0;
            const shippingFee = false ? (state.shippingFee || defaultShipFee) : 0;
            const totalAmount = Math.max(subTotal - voucherDiscount + shippingFee, 0);

            // Tìm draft hiện tại để lấy thông tin editing nếu có
            const currentDraft = state.invoiceDrafts.find(d => d.id === id);

            return {
                id,
                label,
                createdAt: new Date().toISOString(),
                cart,
                subTotal,
                voucherDiscount,
                totalAmount,
                amountReceived: Number((DOM.amountReceived.value || '0').replace(/,/g, '')),
                note: DOM.orderNote.value || '',
                paymentMethod: DOM.paymentBank.checked ? 'bank_transfer' : 'cash',
                delivery: false,
                shippingFee,
                deliveryInfo: {
                    recipientName: '',
                    recipientPhone: '',
                    recipientEmail: '',
                    recipientAddress: ''
                },
                customerMode: DOM.customerExisting.checked ? 'existing' : 'new',
                existingCustomer: state.selectedCustomer ? { ...state.selectedCustomer } : null,
                newCustomer: DOM.customerNew.checked ? {
                    name: DOM.customerName.value.trim(),
                    phone: DOM.customerPhone.value.trim(),
                    email: DOM.customerEmail.value.trim(),
                    address: DOM.customerAddress.value.trim()
                } : null,
                selectedVoucher,
                // Lưu thông tin chỉnh sửa hóa đơn nếu đang ở chế độ edit
                editingInvoiceId: currentDraft?.editingInvoiceId || state.editingInvoiceId || null,
                editingInvoiceCode: currentDraft?.editingInvoiceCode || state.editingInvoiceCode || null
            };
        }

        async function restoreDraft(draft) {
            if (!draft) return;

            console.log('restoreDraft: Input draft:', draft.label);
            console.log('restoreDraft: Input cart has', draft.cart?.length || 0, 'items');

            // Nếu draft không phải đang chỉnh sửa hóa đơn, xóa trạng thái editing
            // Xử lý chế độ chỉnh sửa
            if (draft.editingInvoiceId) {
                state.editingInvoiceId = draft.editingInvoiceId;
                state.editingInvoiceCode = draft.editingInvoiceCode;
                showEditingBanner();
            } else {
                state.editingInvoiceId = null;
                state.editingInvoiceCode = null;
                hideEditingBanner();
            }

            // Chuẩn hóa draft object để tránh lỗi null/undefined
            const normalizedDraft = {
                ...draft,
                cart: (draft.cart || []).map(item => ({ ...item })),
                deliveryInfo: {
                    recipientName: draft.deliveryInfo?.recipientName || '',
                    recipientPhone: draft.deliveryInfo?.recipientPhone || '',
                    recipientEmail: draft.deliveryInfo?.recipientEmail || '',
                    recipientAddress: draft.deliveryInfo?.recipientAddress || ''
                },
                existingCustomer: draft.existingCustomer ? { ...draft.existingCustomer } : null,
                newCustomer: draft.newCustomer ? { ...draft.newCustomer } : null,
                selectedVoucher: draft.selectedVoucher ? { ...draft.selectedVoucher } : null
            };

            // Update draft nếu đã tồn tại trong danh sách
            const index = state.invoiceDrafts.findIndex(item => item.id === normalizedDraft.id);
            if (index >= 0) {
                state.invoiceDrafts[index] = normalizedDraft;
            }

            // Đặt làm invoice đang active
            state.activeInvoiceId = normalizedDraft.id;
            state.activeInvoiceLabel = normalizedDraft.label || 'Hóa đơn';
            updateInvoiceTabs();

            // Xóa form hiện tại và phục hồi dữ liệu
            clearCurrentForm({ keepVouchers: true, keepDraftId: true });
            state.cart = normalizedDraft.cart.map(item => ({ ...item }));
            console.log('restoreDraft: After restore, state.cart has', state.cart.length, 'items');
            console.log('restoreDraft: state.cart =', JSON.stringify(state.cart));
            renderCart();
            console.log('restoreDraft: renderCart() called');

            // Phục hồi payment info
            DOM.amountReceived.value = normalizedDraft.amountReceived != null ? normalizedDraft.amountReceived : 0;
            DOM.orderNote.value = normalizedDraft.note || '';

            if (normalizedDraft.paymentMethod === 'bank_transfer') {
                DOM.paymentBank.checked = true;
                DOM.paymentCash.checked = false;
            } else {
                DOM.paymentCash.checked = true;
                DOM.paymentBank.checked = false;
            }
            DOM.bankNotice.style.display = (normalizedDraft.paymentMethod === 'bank_transfer' && normalizedDraft.delivery) ? 'block' : 'none';

            // Phục hồi delivery info
            // Delivery đã bị xóa, shipping fee = 0
            state.shippingFee = 0;
            // DOM.shippingFee element đã bị xóa

            // Load và phục hồi voucher - chỉ khi có sản phẩm
            if (state.cart.length > 0) {
                if (!state.vouchers.length) {
                    await loadVouchers();
                } else {
                    renderVoucherOptions();
                }
            } else {
                // Ẩn voucher khi không có sản phẩm
                const voucherWrapper = document.querySelector('.voucher-select-wrapper');
                if (voucherWrapper) {
                    voucherWrapper.style.display = 'none';
                }
                state.vouchers = [];
            }

            state.selectedVoucher = null;
            if (normalizedDraft.selectedVoucher) {
                const matched = state.vouchers.find(v => String(v.voucherId) === String(normalizedDraft.selectedVoucher.voucherId));
                if (matched) {
                    state.selectedVoucher = matched;
                } else if (normalizedDraft.selectedVoucher.voucherId) {
                    state.selectedVoucher = { ...normalizedDraft.selectedVoucher };
                    state.vouchers.push(state.selectedVoucher);
                    renderVoucherOptions();
                }
                if (state.selectedVoucher && DOM.voucherSelect) {
                    DOM.voucherSelect.value = String(state.selectedVoucher.voucherId);
                }
            } else if (DOM.voucherSelect) {
                DOM.voucherSelect.value = '';
            }

            // Phục hồi customer info
            console.log('restoreDraft: Restoring customer, mode:', normalizedDraft.customerMode);
            console.log('restoreDraft: existingCustomer:', JSON.stringify(normalizedDraft.existingCustomer));
            console.log('restoreDraft: newCustomer:', JSON.stringify(normalizedDraft.newCustomer));

            if (normalizedDraft.customerMode === 'existing' && normalizedDraft.existingCustomer) {
                DOM.customerExisting.checked = true;
                DOM.customerNew.checked = false;
                DOM.existingCustomerBox.style.display = 'block';
                DOM.newCustomerBox.style.display = 'none';

                // Clone customer object để tránh reference issues
                state.selectedCustomer = JSON.parse(JSON.stringify(normalizedDraft.existingCustomer));

                DOM.selectedCustomerId.value = normalizedDraft.existingCustomer.customerId || '';
                DOM.selectedCustomerInfo.style.display = 'block';

                // existingCustomer có customerName, phoneNumber, fullAddress
                const custName = normalizedDraft.existingCustomer.customerName || normalizedDraft.existingCustomer.name || '';
                const custPhone = normalizedDraft.existingCustomer.phoneNumber || normalizedDraft.existingCustomer.phone || 'Chưa có SĐT';
                const custAddress = normalizedDraft.existingCustomer.fullAddress || normalizedDraft.existingCustomer.address || 'Chưa có địa chỉ';

                console.log('restoreDraft: Displaying customer:', custName, custPhone);

                DOM.selectedCustomerInfo.innerHTML = `
                <div class="d-flex justify-content-between align-items-start">
                    <div>
                        <strong>${custName}</strong><br>
                        <span class="text-muted">${custPhone}</span><br>
                        <small>${custAddress}</small>
                    </div>
                    <button type="button" class="btn btn-sm btn-outline-danger" id="btnDeselectCustomer" title="Bỏ chọn khách hàng">
                        <i class="bi bi-x-lg"></i>
                    </button>
                </div>
            `;
                // Gắn event cho nút bỏ chọn
                const btnDeselect = document.getElementById('btnDeselectCustomer');
                if (btnDeselect) {
                    btnDeselect.addEventListener('click', deselectCustomer);
                }
            } else if (normalizedDraft.customerMode === 'new') {
                DOM.customerNew.checked = true;
                DOM.customerExisting.checked = false;
                DOM.existingCustomerBox.style.display = 'none';
                DOM.newCustomerBox.style.display = 'block';
                state.selectedCustomer = null;
                DOM.selectedCustomerInfo.style.display = 'none';
                DOM.selectedCustomerId.value = '';
                DOM.customerName.value = normalizedDraft.newCustomer?.name || '';
                DOM.customerPhone.value = normalizedDraft.newCustomer?.phone || '';
                DOM.customerEmail.value = normalizedDraft.newCustomer?.email || '';
                DOM.customerAddress.value = normalizedDraft.newCustomer?.address || '';
            } else {
                DOM.customerExisting.checked = true;
                DOM.customerNew.checked = false;
                DOM.selectedCustomerInfo.style.display = 'none';
                DOM.selectedCustomerId.value = '';
                state.selectedCustomer = null;
            }

            updateTotals();
            return normalizedDraft;
        }

        // Hàm sắp xếp hóa đơn theo số thứ tự (hóa đơn chờ luôn ở cuối)
        function sortInvoiceDrafts() {
            state.invoiceDrafts.sort((a, b) => {
                const isAPending = a.label.includes('chờ');
                const isBPending = b.label.includes('chờ');

                // Nếu một trong hai là hóa đơn chờ, đẩy nó ra cuối
                if (isAPending && !isBPending) return 1;  // a ra sau
                if (!isAPending && isBPending) return -1; // b ra sau

                // Nếu cả hai cùng loại (cùng chờ hoặc cùng không chờ), sắp xếp theo số
                const numA = parseInt(a.label.match(/\d+/)?.[0] || '0');
                const numB = parseInt(b.label.match(/\d+/)?.[0] || '0');
                return numA - numB;
            });
            updateInvoiceTabs();
        }

        // Chuyển tất cả draft có giỏ hàng vào danh sách "Hóa đơn chờ" khi rời trang
        function moveAllDraftsToPending() {
            // Cập nhật draft hiện tại trước
            if (state.activeInvoiceId && state.cart.length > 0) {
                upsertActiveDraftFromForm();
            }

            // Lọc các draft có giỏ hàng
            const draftsWithCart = state.invoiceDrafts.filter(draft =>
                draft.cart && draft.cart.length > 0
            );

            if (draftsWithCart.length === 0) {
                console.log('📭 Không có hóa đơn nào cần chuyển vào danh sách chờ');
                return;
            }

            console.log(`📦 Đang chuyển ${draftsWithCart.length} hóa đơn vào danh sách chờ...`);

            draftsWithCart.forEach(draft => {
                // Kiểm tra xem đã có trong pending chưa (theo ID hoặc theo nội dung giỏ hàng)
                const existsInPending = state.pendingInvoices.some(entry => {
                    if (entry.type !== 'draft') return false;

                    // Kiểm tra theo ID
                    if (entry.draft.id === draft.id) return true;

                    // Kiểm tra theo originalPendingId (nếu draft được khôi phục từ pending)
                    if (draft.originalPendingId && entry.draft.id === draft.originalPendingId) return true;
                    if (entry.draft.originalPendingId && entry.draft.originalPendingId === draft.id) return true;

                    return false;
                });

                if (!existsInPending) {
                    const snapshot = {
                        ...draft,
                        cart: (draft.cart || []).map(item => ({ ...item })),
                        deliveryInfo: {
                            recipientName: draft.deliveryInfo?.recipientName || '',
                            recipientPhone: draft.deliveryInfo?.recipientPhone || '',
                            recipientEmail: draft.deliveryInfo?.recipientEmail || '',
                            recipientAddress: draft.deliveryInfo?.recipientAddress || ''
                        },
                        customerMode: draft.customerMode || 'existing',
                        existingCustomer: draft.existingCustomer ? { ...draft.existingCustomer } : null,
                        newCustomer: draft.newCustomer ? { ...draft.newCustomer } : null,
                        selectedVoucher: draft.selectedVoucher ? { ...draft.selectedVoucher } : null,
                        // Giữ lại originalPendingId để tránh duplicate
                        originalPendingId: draft.originalPendingId || draft.id
                    };
                    state.pendingInvoices.push({ type: 'draft', draft: snapshot });
                    console.log(`  ✅ Đã chuyển: ${draft.label}`);
                } else {
                    console.log(`  ⏭️ Bỏ qua (đã có trong pending): ${draft.label}`);
                }
            });

            // Xóa các draft đã chuyển khỏi invoiceDrafts
            state.invoiceDrafts = state.invoiceDrafts.filter(draft =>
                !draft.cart || draft.cart.length === 0
            );

            // Reset active invoice
            state.activeInvoiceId = null;
            state.activeInvoiceLabel = '';
            state.cart = [];

            // Lưu vào LocalStorage
            saveToLocalStorage();
        }

        function addPendingDraft(draft) {
            console.log('addPendingDraft: Adding draft with cart:', draft.cart?.length || 0, 'items');
            console.log('addPendingDraft: Draft customer mode:', draft.customerMode);
            console.log('addPendingDraft: Draft existingCustomer:', JSON.stringify(draft.existingCustomer));
            console.log('addPendingDraft: Draft newCustomer:', JSON.stringify(draft.newCustomer));

            // Deep clone để đảm bảo không mất dữ liệu
            const snapshot = {
                ...draft,
                cart: (draft.cart || []).map(item => ({ ...item })),
                deliveryInfo: {
                    recipientName: draft.deliveryInfo?.recipientName || '',
                    recipientPhone: draft.deliveryInfo?.recipientPhone || '',
                    recipientEmail: draft.deliveryInfo?.recipientEmail || '',
                    recipientAddress: draft.deliveryInfo?.recipientAddress || ''
                },
                customerMode: draft.customerMode || 'existing',
                // Deep clone customer objects để tránh reference issues
                existingCustomer: draft.existingCustomer ? JSON.parse(JSON.stringify(draft.existingCustomer)) : null,
                newCustomer: draft.newCustomer ? JSON.parse(JSON.stringify(draft.newCustomer)) : null,
                selectedVoucher: draft.selectedVoucher ? JSON.parse(JSON.stringify(draft.selectedVoucher)) : null
            };

            console.log('addPendingDraft: Snapshot existingCustomer:', JSON.stringify(snapshot.existingCustomer));
            const existing = state.pendingInvoices.find(entry => entry.type === 'draft' && entry.draft.id === snapshot.id);
            if (existing) {
                existing.draft = snapshot;
            } else {
                state.pendingInvoices.push({ type: 'draft', draft: snapshot });
            }
            removeDraftById(snapshot.id);
            state.activeInvoiceId = null;
            state.activeInvoiceLabel = '';
            updateInvoiceTabs();
            renderPendingInvoices();
            resetPendingDetail();

            // Lưu state ngay lập tức để không mất dữ liệu
            triggerAutoSave();
            console.log('✅ addPendingDraft: Added draft to pending queue. Total pending:', state.pendingInvoices.length);
        }

        function addPendingCompleted(invoice, payload) {
            const exists = state.pendingInvoices.some(entry => entry.type === 'completed' && entry.invoice.invoiceId === invoice.invoiceId);
            if (exists) {
                console.log('addPendingCompleted: Invoice already in pending queue');
                return false;
            }

            // Nếu invoice có _pendingLabel và _pendingNumber từ lần mở trước, sử dụng lại
            let pendingNumber, pendingLabel;
            if (invoice._pendingLabel && invoice._pendingNumber) {
                pendingNumber = invoice._pendingNumber;
                pendingLabel = invoice._pendingLabel;
                console.log('addPendingCompleted: Reusing existing label:', pendingLabel);
            } else {
                // Tạo số thứ tự tăng dần để tránh trùng label
                state.pendingSequence = (state.pendingSequence || 0) + 1;
                pendingNumber = state.pendingSequence;
                pendingLabel = `Hóa đơn chờ ${pendingNumber}`;
                console.log('addPendingCompleted: Creating new label:', pendingLabel);
            }

            // Thêm thuộc tính pendingLabel để hiển thị
            const pendingEntry = {
                type: 'completed',
                invoice: { ...invoice },
                payload,
                pendingNumber,
                pendingLabel
            };

            state.pendingInvoices.push(pendingEntry);
            renderPendingInvoices();
            resetPendingDetail();

            // Lưu state ngay lập tức để không mất dữ liệu khi reload/chuyển trang
            triggerAutoSave();

            console.log('✅ addPendingCompleted: Added invoice to pending queue. Total pending:', state.pendingInvoices.length);
            return true;
        }

        async function resumePendingDraft(index) {
            const entry = state.pendingInvoices[index];
            if (!entry) {
                console.warn('resumePendingDraft: Entry not found at index', index);
                modals.pending.hide();
                return;
            }
            if (entry.type !== 'draft') {
                console.warn('resumePendingDraft: Entry is not a draft, type:', entry.type);
                modals.pending.hide();
                return;
            }

            try {
                console.log('resumePendingDraft: Restoring draft', entry.draft.label);
                console.log('resumePendingDraft: Draft cart has', entry.draft.cart?.length || 0, 'items');
                console.log('resumePendingDraft: Draft customer:', entry.draft.customerMode, JSON.stringify(entry.draft.existingCustomer));

                // Lưu draft hiện tại nếu có
                if (state.activeInvoiceId && state.cart.length > 0) {
                    upsertActiveDraftFromForm();
                }

                // Clone draft để tránh mutation
                const draft = JSON.parse(JSON.stringify(entry.draft));

                // Thu thập các số hóa đơn hiện có (bỏ qua hóa đơn chờ)
                const extractNumber = (label = '') => parseInt(label.match(/\d+/)?.[0] || '0', 10);
                const normalDrafts = state.invoiceDrafts.filter(d => !d.label.includes('chờ'));
                const existingNumbers = normalDrafts
                    .map(d => extractNumber(d.label))
                    .filter(num => num > 0);
                const existingNumberSet = new Set(existingNumbers);

                const originalNumber = extractNumber(draft.label);
                let assignedNumber;

                if (originalNumber > 0 && !existingNumberSet.has(originalNumber)) {
                    assignedNumber = originalNumber;
                } else {
                    let candidate = 1;
                    while (existingNumberSet.has(candidate)) {
                        candidate += 1;
                    }
                    assignedNumber = candidate;
                }

                // Lưu ID gốc từ pending để tránh duplicate khi chuyển trang
                const originalPendingId = draft.originalPendingId || draft.id;

                // Tạo ID mới cho draft được khôi phục
                draft.id = `draft-${Date.now()}`;
                draft.label = `Hóa đơn ${assignedNumber}`;
                draft.originalPendingId = originalPendingId;

                console.log('resumePendingDraft: Assigned number', assignedNumber, 'to draft');
                console.log('resumePendingDraft: Removing from pending queue, index:', index);

                // Xóa khỏi pending TRƯỚC
                state.pendingInvoices.splice(index, 1);

                console.log('resumePendingDraft: Pending invoices remaining:', state.pendingInvoices.length);

                // Thêm draft vào danh sách
                state.invoiceDrafts.push(draft);

                // Restore và sắp xếp lại
                await restoreDraft(draft);
                sortInvoiceDrafts();

                // Lưu state ngay lập tức
                triggerAutoSave();

                console.log('resumePendingDraft: Restore complete');
                SafeToast.success(`Đã khôi phục ${draft.label}`, 'Hóa đơn chờ');

            } catch (error) {
                console.error('resumePendingDraft: Error restoring draft:', error);
                SafeToast.error('Có lỗi khi khôi phục hóa đơn', 'Lỗi');
            } finally {
                // LUÔN đóng modal và reset UI dù có lỗi hay không
                resetPendingDetail();
                renderPendingInvoices();
                modals.pending.hide();
            }
        }

        function openCompletedInvoice(index) {
            const entry = state.pendingInvoices[index];
            if (!entry) {
                console.warn('openCompletedInvoice: Entry not found at index', index);
                return;
            }
            if (entry.type !== 'completed') {
                console.warn('openCompletedInvoice: Entry is not completed, type:', entry.type);
                return;
            }

            console.log('openCompletedInvoice: Opening invoice', entry.pendingLabel);
            upsertActiveDraftFromForm();

            // Xóa khỏi pending queue (vì đã mở ra ngoài màn hình)
            state.pendingInvoices.splice(index, 1);

            state.activeInvoiceId = `completed-${entry.invoice.invoiceId}`;
            // Sử dụng pendingLabel thay vì invoiceCode
            state.activeInvoiceLabel = entry.pendingLabel || entry.invoice.invoiceCode || 'Hóa đơn';
            updateInvoiceTabs();

            // Lưu invoice và payload để có thể đưa lại vào pending nếu cần
            state.lastInvoice = entry.invoice;
            state.lastPayload = entry.payload;

            // Lưu pendingLabel vào invoice để restore đúng label khi đưa lại vào queue
            state.lastInvoice._pendingLabel = entry.pendingLabel;
            state.lastInvoice._pendingNumber = entry.pendingNumber;

            // Hiển thị sản phẩm từ invoice vào cart (chỉ để xem, không cho phép chỉnh sửa)
            state.cart = (entry.invoice.items || []).map(item => ({
                productDetailId: item.productDetailId,
                productName: item.productName,
                price: item.unitPrice,
                qty: item.quantity,
                color: item.color || '-',
                size: item.size || 'Freesize',
                image: item.image || '/images/default-product.png'
            }));

            renderCart();
            renderReceipt(entry.invoice, entry.payload);
            renderPostCheckout(entry.invoice, entry.payload);
            updateDeliveryBoard(entry.invoice, entry.payload);
            applyBankTransferArtifacts(entry.invoice);

            // Cập nhật lại pending list
            renderPendingInvoices();
            resetPendingDetail();
            modals.pending.hide();
        }

        function handlePendingView(index) {
            const entry = state.pendingInvoices[index];
            if (!entry) {
                console.warn('handlePendingView: Entry not found at index', index);
                return;
            }
            console.log('handlePendingView:', entry.type, index);
            // KHÔNG gọi upsertActiveDraftFromForm() ở đây - chỉ hiển thị detail
            showPendingDetail(entry, index);
        }

        function handlePendingPayment(index) {
            const entry = state.pendingInvoices[index];
            if (!entry || entry.type !== 'completed') {
                SafeToast.error('Chỉ có thể thanh toán hóa đơn đã hoàn tất');
                return;
            }

            // Mở modal thanh toán
            modals.pending.hide();

            // Load hóa đơn vào màn hình chính để thanh toán
            state.lastInvoice = entry.invoice;
            state.lastPayload = entry.payload;

            // Hiển thị thông tin thanh toán
            renderReceipt(entry.invoice, entry.payload);
            updateDeliveryBoard(entry.invoice, entry.payload);
            renderPostCheckout(entry.invoice, entry.payload);

            // Xóa khỏi danh sách hóa đơn chờ
            state.pendingInvoices.splice(index, 1);
            renderPendingInvoices();

            Toast.success('Đã tải hóa đơn. Vui lòng xác nhận thanh toán.');
        }

        // Chỉnh sửa hóa đơn từ danh sách chờ (đã bị hủy thanh toán)
        async function handlePendingEdit(index) {
            const entry = state.pendingInvoices[index];
            if (!entry || entry.type !== 'completed') {
                SafeToast.error('Không thể chỉnh sửa hóa đơn này');
                return;
            }

            const invoice = entry.invoice;
            if (!invoice.paymentCancelled) {
                SafeToast.error('Chỉ có thể chỉnh sửa hóa đơn đã hủy thanh toán');
                return;
            }

            try {
                // Gọi API để lấy chi tiết hóa đơn
                const response = await fetch(`/pos/api/invoices/${invoice.invoiceId}/edit`);
                const result = await response.json();

                if (!result.success) {
                    SafeToast.warning(result.message || 'Không thể chỉnh sửa hóa đơn này');
                    return;
                }

                // Đóng modal pending
                modals.pending.hide();

                // Load sản phẩm từ hóa đơn vào giỏ hàng
                state.cart = (result.items || []).map(item => ({
                    productDetailId: item.id_product_detail,
                    productName: item.products_name,
                    colorName: item.color_name || '-',
                    sizeName: item.size_name || 'Freesize',
                    price: Number(item.unit_price),
                    qty: Number(item.quantity),
                    stock: Number(item.stock_quantity) + Number(item.quantity),
                    imageUrl: item.url_name || '/images/default-product.png'
                }));

                // Lưu invoiceId đang chỉnh sửa
                state.editingInvoiceId = invoice.invoiceId;
                state.editingInvoiceCode = invoice.invoiceCode;

                // Tạo tab mới cho việc chỉnh sửa
                const editDraft = {
                    id: `edit-${Date.now()}-${state.editingInvoiceId}`,
                    label: `Sửa: ${state.editingInvoiceCode}`,
                    createdAt: new Date().toISOString(),
                    cart: [...state.cart],
                    editingInvoiceId: state.editingInvoiceId,
                    editingInvoiceCode: state.editingInvoiceCode,
                    subTotal: 0,
                    voucherDiscount: 0,
                    totalAmount: 0,
                    amountReceived: 0,
                    note: '',
                    paymentMethod: 'bank_transfer',
                    delivery: false,
                    shippingFee: 0
                };

                // Thêm tab mới vào đầu danh sách
                state.invoiceDrafts.unshift(editDraft);
                state.activeInvoiceId = editDraft.id;
                state.activeInvoiceLabel = editDraft.label;

                // Xóa hóa đơn khỏi danh sách chờ
                state.pendingInvoices.splice(index, 1);

                // Render giỏ hàng
                renderCart();
                updateTotals();
                updateInvoiceTabs();
                renderPendingInvoices();

                // Hiển thị banner đang chỉnh sửa
                showEditingBanner();

                // Lưu state
                triggerAutoSave();

                SafeToast.info(`Đang chỉnh sửa hóa đơn ${state.editingInvoiceCode}. Thêm/xóa sản phẩm và nhấn Thanh toán để cập nhật.`, 'Chỉnh sửa hóa đơn');

            } catch (error) {
                console.error('Error loading invoice for edit:', error);
                SafeToast.error('Lỗi khi tải thông tin hóa đơn: ' + error.message, 'Lỗi');
            }
        }

        async function handlePendingUndo(index) {
            if (index < 0 || index >= state.pendingInvoices.length) return;

            const entry = state.pendingInvoices[index];
            const itemType = entry.type === 'draft' ? 'hóa đơn nháp' : 'hóa đơn';

            // Nếu là hóa đơn completed (đã tạo trên server), cần xác nhận và xóa trên server
            if (entry.type === 'completed') {
                const invoiceCode = entry.invoice.invoiceCode || entry.pendingLabel;
                if (!confirm(`Bạn có chắc muốn xóa hóa đơn "${invoiceCode}"?\n\nHóa đơn sẽ bị xóa khỏi hệ thống và sản phẩm sẽ được hoàn lại kho.`)) {
                    return;
                }

                try {
                    // Gọi API xóa hóa đơn trên server
                    const response = await fetch(`/pos/api/invoices/${entry.invoice.invoiceId}`, {
                        method: 'DELETE',
                        headers: { 'Content-Type': 'application/json' }
                    });

                    const result = await response.json();

                    if (result.success) {
                        // Xóa khỏi danh sách pending
                        state.pendingInvoices.splice(index, 1);
                        renderPendingInvoices();

                        // Load lại sản phẩm để cập nhật số lượng
                        await loadProducts();

                        SafeToast.success(`Đã xóa hóa đơn "${invoiceCode}" và hoàn lại sản phẩm vào kho`, 'Xóa hóa đơn');
                    } else {
                        SafeToast.error(result.message || 'Không thể xóa hóa đơn', 'Lỗi');
                    }
                } catch (error) {
                    console.error('Error deleting invoice:', error);
                    SafeToast.error('Lỗi khi xóa hóa đơn: ' + error.message, 'Lỗi');
                }
            } else {
                // Hóa đơn draft (chưa tạo trên server) - chỉ xóa khỏi danh sách
                if (!confirm(`Bạn có chắc muốn xóa ${itemType} này khỏi danh sách?`)) {
                    return;
                }

                state.pendingInvoices.splice(index, 1);
                renderPendingInvoices();
                SafeToast.success('Đã xóa hóa đơn nháp', 'Xóa');
            }

            // Cập nhật selected index
            if (state.pendingSelectedIndex != null) {
                if (state.pendingSelectedIndex === index) {
                    resetPendingDetail();
                } else if (state.pendingSelectedIndex > index) {
                    state.pendingSelectedIndex -= 1;
                    const entry = state.pendingInvoices[state.pendingSelectedIndex];
                    if (entry) {
                        showPendingDetail(entry, state.pendingSelectedIndex);
                    } else {
                        resetPendingDetail();
                    }
                }
            }

            // Lưu state
            triggerAutoSave();
        }

        async function confirmPendingPayment(index) {
            const entry = state.pendingInvoices[index];
            if (!entry || entry.type !== 'draft' || entry.draft.status !== 'PENDING_PAYMENT') {
                showToast('Lỗi: Không tìm thấy hóa đơn chờ thanh toán', 'error');
                return;
            }

            if (!confirm('Xác nhận khách hàng đã thanh toán?')) {
                return;
            }

            const invoiceId = entry.draft.invoiceId;
            if (!invoiceId) {
                showToast('Lỗi: Không tìm thấy invoice ID', 'error');
                return;
            }

            try {
                // Call API to update payment status
                const response = await fetch(`/pos/api/payments/${invoiceId}/confirm`, {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json'
                    }
                });

                if (!response.ok) {
                    throw new Error('Failed to confirm payment');
                }

                const result = await response.json();

                if (result.success) {
                    showToast('Đã xác nhận thanh toán thành công', 'success');

                    // Remove from pending list
                    state.pendingInvoices.splice(index, 1);

                    // Delete draft from server
                    // DISABLED: draft API not available
                    // await deleteDraftFromServer(entry.draft.id);

                    // Refresh drafts list
                    // DISABLED: draft API not available
                    // await loadDraftsFromServer();

                    renderPendingInvoices();
                    resetPendingDetail();
                } else {
                    showToast(result.message || 'Không thể xác nhận thanh toán', 'error');
                }
            } catch (error) {
                console.error('Error confirming payment:', error);
                showToast('Lỗi khi xác nhận thanh toán', 'error');
            }
        }

        function viewPendingPaymentInvoice(index) {
            const entry = state.pendingInvoices[index];
            if (!entry || entry.type !== 'draft' || entry.draft.status !== 'PENDING_PAYMENT') {
                showToast('Lỗi: Không tìm thấy hóa đơn', 'error');
                return;
            }

            const invoiceId = entry.draft.invoiceId;
            if (!invoiceId) {
                showToast('Lỗi: Không tìm thấy invoice ID', 'error');
                return;
            }

            // Open invoice in new tab
            window.open(`/invoice/${invoiceId}`, '_blank');
        }

        async function payFromPendingInvoice(index) {
            const entry = state.pendingInvoices[index];
            if (!entry || entry.type !== 'completed') {
                SafeToast.error('Chỉ có thể thanh toán hóa đơn đã hoàn tất');
                return;
            }

            // Đóng modal hóa đơn chờ
            modals.pending.hide();

            // Lưu trạng thái form hiện tại trước khi load hóa đơn mới
            upsertActiveDraftFromForm();

            // Load hóa đơn vào màn hình chính
            state.lastInvoice = entry.invoice;
            state.lastPayload = entry.payload;

            // Xóa khỏi danh sách hóa đơn chờ
            state.pendingInvoices.splice(index, 1);

            // Cập nhật invoice tab
            state.activeInvoiceId = `completed-${entry.invoice.invoiceId}`;
            state.activeInvoiceLabel = entry.pendingLabel || entry.invoice.invoiceCode || 'Hóa đơn';
            updateInvoiceTabs();

            // Hiển thị sản phẩm từ invoice vào cart (chỉ để xem)
            state.cart = (entry.invoice.items || []).map(item => ({
                productDetailId: item.productDetailId,
                productName: item.productName,
                colorName: item.color || '-',
                sizeName: item.size || 'Freesize',
                price: item.unitPrice,
                qty: item.quantity,
                stock: 9999,
                imageUrl: item.image || '/images/default-product.png'
            }));

            // Render UI
            renderCart();
            renderReceipt(entry.invoice, entry.payload);
            renderPostCheckout(entry.invoice, entry.payload);
            updateDeliveryBoard(entry.invoice, entry.payload);
            applyBankTransferArtifacts(entry.invoice);

            // Cập nhật lại pending list
            renderPendingInvoices();
            resetPendingDetail();

            SafeToast.success('Đã tải hóa đơn. Vui lòng xác nhận thanh toán.', 'Sẵn sàng thanh toán');
        }

        function renderPendingInvoices() {
            if (!state.pendingInvoices.length) {
                DOM.pendingInvoiceBody.innerHTML = '<tr class="text-center text-muted"><td colspan="6">Chưa có hóa đơn chờ</td></tr>';
                resetPendingDetail();
                return;
            }
            DOM.pendingInvoiceBody.innerHTML = state.pendingInvoices.map((entry, idx) => {
                let code = '';
                let customerName = 'Khách lẻ';
                let total = 0;

                // Tất cả hóa đơn trong pending đều hiển thị "Chờ thanh toán"
                const typeBadge = '<span class="badge rounded-pill bg-warning text-dark">Chờ thanh toán</span>';
                const rowClass = ' class="table-warning"';

                if (entry.type === 'draft') {
                    code = entry.draft.label || `Hóa đơn tạm ${idx + 1}`;
                    const customer = entry.draft.customerMode === 'existing' ? entry.draft.existingCustomer : entry.draft.newCustomer;
                    if (customer) {
                        // existingCustomer có customerName, newCustomer có name
                        customerName = customer.customerName || customer.name || 'Khách lẻ';
                        const phone = customer.phoneNumber || customer.phone;
                        // Chỉ hiển thị số điện thoại nếu có và không phải "Khách lẻ"
                        if (phone && customerName !== 'Khách lẻ') {
                            customerName += ` (${phone})`;
                        }
                    }
                    const subTotal = entry.draft.cart.reduce((sum, item) => sum + Number(item.price || 0) * Number(item.qty || 0), 0);
                    const draftDiscount = entry.draft.voucherDiscount || 0;
                    const draftShipping = entry.draft.shippingFee || 0;
                    total = entry.draft.totalAmount != null
                        ? entry.draft.totalAmount
                        : Math.max(subTotal - draftDiscount + draftShipping, 0);
                } else {
                    // Sử dụng pendingLabel thay vì invoiceCode
                    code = entry.pendingLabel || entry.invoice.invoiceCode;
                    const payload = entry.payload;
                    customerName = payload?.customerDisplayName || entry.invoice.recipientName || 'Khách lẻ';
                    const phone = payload?.customerDisplayPhone || entry.invoice.recipientPhone;
                    // Chỉ hiển thị số điện thoại nếu có giá trị, không rỗng, và không phải "Khách lẻ"
                    if (phone && phone.trim() && customerName !== 'Khách lẻ') {
                        customerName += ` (${phone})`;
                    }
                    total = entry.invoice.totalAmount;
                }

                // Thêm nút "Thanh toán" và "Chỉnh sửa" cho hóa đơn đã hoàn tất (completed)
                let actionButtons = '';
                if (entry.type === 'completed') {
                    // Nếu hóa đơn bị hủy thanh toán, thêm nút chỉnh sửa
                    const editBtn = entry.invoice.paymentCancelled
                        ? `<button class="btn btn-outline-warning" data-edit="${idx}" title="Chỉnh sửa">
                            <i class="bi bi-pencil"></i>
                        </button>`
                        : '';
                    actionButtons = `
                        <button class="btn btn-outline-success" data-pay="${idx}" title="Thanh toán">
                            <i class="bi bi-cash-coin"></i>
                        </button>
                        ${editBtn}
                        <button class="btn btn-outline-primary" data-view="${idx}" title="Xem chi tiết">
                            <i class="bi bi-eye"></i>
                        </button>
                        <button class="btn btn-outline-danger" data-undo="${idx}" title="Xóa">
                            <i class="bi bi-trash"></i>
                        </button>
                    `;
                } else {
                    actionButtons = `
                        <button class="btn btn-outline-primary" data-view="${idx}" title="Xem chi tiết">
                            <i class="bi bi-eye"></i>
                        </button>
                        <button class="btn btn-outline-danger" data-undo="${idx}" title="Xóa">
                            <i class="bi bi-trash"></i>
                        </button>
                    `;
                }

                return `<tr${rowClass}>
                <td>${idx + 1}</td>
                <td>${typeBadge}</td>
                <td>${code}</td>
                <td>${customerName}</td>
                <td class="text-end">${fmt(total)}</td>
                <td class="text-center">
                    <div class="btn-group btn-group-sm" role="group">
                        ${actionButtons}
                    </div>
                </td>
            </tr>`;
            }).join('');

            // Event listeners
            DOM.pendingInvoiceBody.querySelectorAll('[data-pay]').forEach(btn => btn.addEventListener('click', () => {
                handlePendingPayment(Number(btn.dataset.pay));
            }));
            DOM.pendingInvoiceBody.querySelectorAll('[data-edit]').forEach(btn => btn.addEventListener('click', () => {
                handlePendingEdit(Number(btn.dataset.edit));
            }));
            DOM.pendingInvoiceBody.querySelectorAll('[data-view]').forEach(btn => btn.addEventListener('click', () => {
                handlePendingView(Number(btn.dataset.view));
            }));
            DOM.pendingInvoiceBody.querySelectorAll('[data-undo]').forEach(btn => btn.addEventListener('click', () => {
                handlePendingUndo(Number(btn.dataset.undo));
            }));
            if (state.pendingSelectedIndex != null) {
                const entry = state.pendingInvoices[state.pendingSelectedIndex];
                if (entry) {
                    showPendingDetail(entry, state.pendingSelectedIndex);
                } else {
                    resetPendingDetail();
                }
            }
        }

        function renderProductSelection(groups = state.groupedProducts) {
            if (!groups || !groups.length) {
                modalProductBody.innerHTML = '<tr class="text-center text-muted"><td colspan="10">Không có sản phẩm</td></tr>';
                return;
            }
            modalProductBody.innerHTML = groups.map((group, idx) => {
                const variant = group.defaultVariant || group.variants[0] || null;
                const sizeOptions = buildSizeOptions(group, variant ? variant.sizeName : null);
                const price = variant ? variant.price : 0;
                const stock = variant ? variant.quantity : 0;
                return `
            <tr data-modal-group="${group.key}">
                <td>${idx + 1}</td>
                <td>${group.productCode || '-'}</td>
                <td>${group.productName || ''}</td>
                <td>${group.categoryName || '-'}</td>
                <td>${group.brandName || '-'}</td>
                <td>${group.colorName || '-'}</td>
                <td>
                    <select class="form-select form-select-sm modal-size-select" data-group="${group.key}">
                        ${sizeOptions}
                    </select>
                </td>
                <td class="text-end" data-modal-price="${group.key}">${fmt(price)}</td>
                <td class="text-center" data-modal-stock="${group.key}">${stock}</td>
                <td class="text-center"><button class="btn btn-sm btn-outline-primary" data-modal-add="${group.key}">Chọn</button></td>
            </tr>`;
            }).join('');

            modalProductBody.querySelectorAll('.modal-size-select').forEach(select => {
                select.addEventListener('change', handleModalSizeChange);
            });

            modalProductBody.querySelectorAll('[data-modal-add]').forEach(btn => {
                btn.addEventListener('click', () => addGroupVariantToCartFromModal(btn.dataset.modalAdd));
            });
        }

        function handleModalSizeChange(event) {
            const select = event.target;
            if (!select || !select.dataset.group) {
                return;
            }
            const groupKey = select.dataset.group;
            const variant = getVariantForGroup(groupKey, select.value);
            updateModalVariantDisplay(groupKey, variant);
        }

        function updateModalVariantDisplay(groupKey, variant) {
            const priceEl = modalProductBody.querySelector(`[data-modal-price="${groupKey}"]`);
            const stockEl = modalProductBody.querySelector(`[data-modal-stock="${groupKey}"]`);
            if (priceEl) {
                priceEl.textContent = fmt(variant ? variant.price : 0);
            }
            if (stockEl) {
                stockEl.textContent = variant ? variant.quantity : 0;
            }
        }

        function addGroupVariantToCartFromModal(groupKey) {
            const select = modalProductBody.querySelector(`.modal-size-select[data-group="${groupKey}"]`);
            const size = select ? select.value : null;
            const variant = getVariantForGroup(groupKey, size);
            if (!variant) {
                alert('Không tìm thấy size phù hợp cho sản phẩm.');
                return;
            }

            // Bỏ qua kiểm tra và cho phép thêm trực tiếp

            addToCart(variant);
            modals.product.hide();
        }

        // ===== EVENT LISTENERS =====
        safeAddEvent(DOM.btnStartOrder, 'click', async () => {
            // ANTI-SPAM: Throttle cho nút bắt đầu
            if (!antiSpam.canExecute('startOrder', 1000)) {
                return;
            }

            state.invoiceStarted = true;
            DOM.startPanel.style.display = 'none';
            DOM.workspace.style.display = 'block';

            // Luôn load sản phẩm khi bắt đầu bán hàng
            // Không load voucher ngay, chỉ load khi có sản phẩm trong giỏ hàng
            await loadProducts();
            // await loadVouchers(); // Chỉ load khi có sản phẩm

            // Kiểm tra và khôi phục dữ liệu đã lưu
            const hasRestoredData = loadFromLocalStorage();

            if (hasRestoredData && state.invoiceDrafts.length > 0) {
                // Hiển thị thông báo cho người dùng
                SafeToast.info(
                    `Đã khôi phục ${state.invoiceDrafts.length} hóa đơn từ phiên trước`,
                    'Phục hồi dữ liệu',
                    { duration: 4000 }
                );

                // Khôi phục hóa đơn đang active hoặc hóa đơn đầu tiên
                if (state.activeInvoiceId) {
                    const activeDraft = state.invoiceDrafts.find(d => d.id === state.activeInvoiceId);
                    if (activeDraft) {
                        await restoreDraft(activeDraft);
                    } else {
                        await restoreDraft(state.invoiceDrafts[0]);
                    }
                } else {
                    await restoreDraft(state.invoiceDrafts[0]);
                }
            } else {
                // Tạo hóa đơn đầu tiên nếu chưa có
                if (state.invoiceDrafts.length === 0) {
                    await createNewInvoiceSession();
                }
            }
        });

        safeAddEvent(DOM.btnSearch, 'click', () => loadProducts(DOM.search.value));
        safeAddEvent(DOM.btnReload, 'click', () => {
            DOM.search.value = '';
            loadProducts();
        });
        safeAddEvent(DOM.search, 'keydown', e => {
            if (e.key === 'Enter') {
                e.preventDefault();
                loadProducts(DOM.search.value);
            }
        });

        // Debounce search - tự động tìm kiếm sau 500ms không gõ
        let searchDebounceTimer = null;
        safeAddEvent(DOM.search, 'input', () => {
            clearTimeout(searchDebounceTimer);
            searchDebounceTimer = setTimeout(() => {
                const keyword = DOM.search.value.trim();
                if (keyword.length >= 2 || keyword.length === 0) {
                    loadProducts(keyword);
                }
            }, 500);
        });

        // Event listener cho bộ lọc thương hiệu
        safeAddEvent(DOM.brandFilter, 'change', () => {
            applyBrandFilter();
        });

        safeAddEvent(DOM.btnChooseProduct, 'click', () => {
            modalProductName.value = '';
            modalBrandName.value = '';
            renderProductSelection(state.groupedProducts);
            modals.product.show();
        });

        const btnModalFetch = document.getElementById('btnModalFetch');
        if (btnModalFetch) {
            btnModalFetch.addEventListener('click', () => {
                const keyword = `${modalProductName.value || ''} ${modalBrandName.value || ''}`.trim();
                if (keyword) {
                    loadProducts(keyword);
                } else {
                    renderProductSelection(state.groupedProducts);
                }
            });
        }

        safeAddEvent(DOM.btnClearCart, 'click', () => {
            if (!state.cart.length) return;
            if (confirm('Bạn có chắc muốn xóa toàn bộ giỏ hàng?')) {
                state.cart = [];
                renderCart();
            }
        });

        safeAddEvent(DOM.voucherSelect, 'change', () => {
            const value = DOM.voucherSelect.value;
            if (!value) {
                state.selectedVoucher = null;
            } else {
                state.selectedVoucher = state.vouchers.find(v => String(v.voucherId) === value) || null;
            }
            updateTotals();
            triggerAutoSave(); // Auto-save khi chọn voucher
        });

        safeAddEvent(DOM.amountReceived, 'input', updateTotals);

        safeAddEvent(DOM.chkDelivery, 'change', () => {
            // Delivery đã bị xóa, luôn shipping = 0
            state.shippingFee = 0;
            DOM.shippingFee.textContent = fmt(0);
            DOM.bankNotice.style.display = 'none';
            updateTotals();
        });

        safeAddEvent(DOM.paymentCash, 'change', () => {
            if (DOM.paymentCash.checked) {
                DOM.bankNotice.style.display = 'none';
                if (DOM.cashPaymentSection) {
                    DOM.cashPaymentSection.style.display = 'block';
                }
            }
        });
        safeAddEvent(DOM.paymentBank, 'change', () => {
            if (DOM.paymentBank.checked) {
                DOM.bankNotice.style.display = false ? 'block' : 'none';
                if (DOM.cashPaymentSection) {
                    DOM.cashPaymentSection.style.display = 'block';
                }
            }
        });

        // Function tính tổng tiền cần thanh toán
        function computeGrandTotal() {
            // Lấy giá trị từ DOM element grandTotal (đã được tính sẵn bởi updateTotals)
            if (DOM.grandTotal && DOM.grandTotal.textContent) {
                // Parse string "259.000 đ" thành số 259000
                const text = DOM.grandTotal.textContent.replace(/[^\d]/g, ''); // Xóa tất cả ký tự không phải số
                return Number(text) || 0;
            }

            // Fallback: tính từ cart nếu không có DOM
            const subTotal = state.cart.reduce((sum, item) => sum + item.price * item.qty, 0);
            const discount = computeVoucherDiscount(subTotal);
            const shipping = false ? state.shippingFee : 0;
            return Math.max(subTotal - discount + shipping, 0);
        }

        safeAddEvent(DOM.btnFindCustomer, 'click', () => searchCustomers(DOM.customerSearch.value));
        safeAddEvent(DOM.customerSearch, 'keydown', e => {
            if (e.key === 'Enter') {
                e.preventDefault();
                searchCustomers(DOM.customerSearch.value);
            }
        });

        safeAddEvent(DOM.customerExisting, 'change', () => {
            if (DOM.customerExisting.checked) {
                DOM.existingCustomerBox.style.display = 'block';
                DOM.newCustomerBox.style.display = 'none';
            }
        });
        safeAddEvent(DOM.customerNew, 'change', () => {
            if (DOM.customerNew.checked) {
                DOM.existingCustomerBox.style.display = 'none';
                DOM.newCustomerBox.style.display = 'block';
                state.selectedCustomer = null;
                DOM.selectedCustomerId.value = '';
                DOM.selectedCustomerInfo.style.display = 'none';
            }
        });

        // Initialize payment modal instance
        let paymentModalInstance = null;
        if (DOM.paymentModal) {
            paymentModalInstance = new bootstrap.Modal(DOM.paymentModal, {
                backdrop: 'static',
                keyboard: false
            });
        }

        // Open payment modal
        safeAddEvent(DOM.btnOpenPaymentModal, 'click', () => {
            if (state.cart.length === 0) {
                SafeToast.warning('Vui lòng thêm sản phẩm vào giỏ hàng!');
                return;
            }

            // Update modal values
            const subTotal = state.cart.reduce((sum, item) => sum + item.price * item.qty, 0);
            const discount = computeVoucherDiscount(subTotal);
            const shipping = false ? state.shippingFee : 0;
            const grandTotal = Math.max(subTotal - discount + shipping, 0);

            DOM.paymentModalSubtotal.textContent = fmt(subTotal);
            DOM.paymentModalDiscount.textContent = fmt(discount);
            DOM.paymentModalGrandTotal.textContent = fmt(grandTotal);

            // Show modal
            if (paymentModalInstance) {
                paymentModalInstance.show();
            }
        });

        safeAddEvent(DOM.btnConfirmPayment, 'click', () => {
            // ANTI-SPAM: Throttle cho nút thanh toán
            if (!antiSpam.canExecute('checkout', 1000)) {
                return;
            }

            // LƯU TRẠNG THÁI CHECKBOX IN HÓA ĐƠN TRƯỚC KHI ĐÓNG MODAL
            // Để sử dụng khi thanh toán chuyển khoản thành công (modal đã đóng)
            state.shouldPrintInvoice = DOM.printInvoiceCheckbox && DOM.printInvoiceCheckbox.checked;
            console.log('📝 Lưu trạng thái in hóa đơn:', state.shouldPrintInvoice);

            // KHÔNG xóa giỏ hàng ngay - chỉ xóa sau khi thanh toán thành công
            // Backup giỏ hàng để restore nếu thanh toán thất bại
            const cartBackup = [...state.cart];

            // Thực hiện thanh toán với dữ liệu backup
            checkout(cartBackup);

            // Close modal after checkout
            if (paymentModalInstance) {
                paymentModalInstance.hide();
            }
        });

        document.addEventListener('keydown', e => {
            if (e.key === 'F9') {
                e.preventDefault();
                if (!antiSpam.canExecute('checkout', 1000)) {
                    return;
                }
                checkout();
            }
        });

        // CẢI TIẾN: Nút in hóa đơn
        safeAddEvent(DOM.btnPrintInvoice, 'click', printInvoice);

        // Hàm tạo modal xác nhận thanh toán
        function showConfirmPaymentModal() {
            return new Promise((resolve) => {
                const modal = document.createElement('div');
                modal.className = 'modal fade';
                modal.innerHTML = `
                    <div class="modal-dialog modal-dialog-centered">
                        <div class="modal-content">
                            <div class="modal-header bg-success text-white">
                                <h5 class="modal-title">
                                    <i class="bi bi-check-circle me-2"></i>Xác nhận thanh toán
                                </h5>
                                <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                            </div>
                            <div class="modal-body text-center py-4">
                                <i class="bi bi-cash-coin text-success" style="font-size: 3rem;"></i>
                                <h5 class="mt-3 mb-2">Xác nhận khách hàng đã thanh toán?</h5>
                                <p class="text-muted">Hành động này sẽ đánh dấu đơn hàng là đã hoàn tất.</p>
                            </div>
                            <div class="modal-footer justify-content-center">
                                <button type="button" class="btn btn-secondary px-4" data-action="cancel">
                                    <i class="bi bi-x-circle me-1"></i>Hủy
                                </button>
                                <button type="button" class="btn btn-success px-4" data-action="confirm">
                                    <i class="bi bi-check-circle me-1"></i>Xác nhận
                                </button>
                            </div>
                        </div>
                    </div>
                `;

                document.body.appendChild(modal);
                const bsModal = new bootstrap.Modal(modal);

                modal.addEventListener('click', (e) => {
                    const action = e.target.closest('[data-action]')?.dataset.action;
                    if (action === 'confirm') {
                        bsModal.hide();
                        resolve(true);
                    } else if (action === 'cancel') {
                        bsModal.hide();
                        resolve(false);
                    }
                });

                modal.addEventListener('hidden.bs.modal', () => {
                    document.body.removeChild(modal);
                });

                bsModal.show();
            });
        }

        // Nút đóng/ẩn hóa đơn
        safeAddEvent(DOM.btnDeleteInvoice, 'click', async () => {
            if (!state.lastInvoice) {
                SafeToast.warning('Không có hóa đơn để đóng.');
                return;
            }

            // Kiểm tra nếu hóa đơn chưa thanh toán (bank_transfer pending)
            if (state.lastInvoice.paymentMethod === 'bank_transfer' && state.lastInvoice.status !== 'confirmed') {
                // Confirm xóa hóa đơn
                const choice = confirm(
                    'Hóa đơn chưa được thanh toán!\n\n' +
                    '⚠️ Chọn OK: Xóa hóa đơn và hoàn trả sản phẩm vào kho\n' +
                    '⚠️ Chọn Cancel: Hủy thao tác'
                );

                if (!choice) {
                    return;
                }

                // Xóa hóa đơn
                try {
                    const res = await fetch(`/pos/api/invoices/${state.lastInvoice.invoiceId}`, {
                        method: 'DELETE',
                        headers: { 'Content-Type': 'application/json' }
                    });
                    const result = await res.json();

                    if (result.success) {
                        SafeToast.success('Đã xóa hóa đơn và hoàn trả sản phẩm vào kho', 'Xóa hóa đơn');
                        loadProducts(); // Cập nhật số lượng sản phẩm
                    } else {
                        SafeToast.error(result.message || 'Lỗi khi xóa hóa đơn', 'Lỗi');
                    }
                } catch (err) {
                    console.error('Error deleting invoice:', err);
                    SafeToast.error('Lỗi khi xóa hóa đơn', 'Lỗi');
                }
            } else {
                // Hóa đơn đã thanh toán - chỉ ẩn giao diện
                SafeToast.success('Đã đóng hóa đơn.', 'Đóng hóa đơn');
            }

            // Reset lastInvoice và lastPayload
            state.lastInvoice = null;
            state.lastPayload = null;

            // Ẩn các phần liên quan
            DOM.receipt.style.display = 'none';
            DOM.bankQrWrapper.style.display = 'none';
            DOM.paymentConfirmationStatus.style.display = 'none';

            // Nếu đang ở tab completed, chuyển về tab draft hiện có (không tạo mới)
            if (state.activeInvoiceId && state.activeInvoiceId.startsWith('completed-')) {
                state.activeInvoiceId = null;
                state.activeInvoiceLabel = '';

                if (state.invoiceDrafts.length > 0) {
                    // Chuyển về tab draft đầu tiên
                    await restoreDraft(state.invoiceDrafts[0]);
                } else {
                    // Không có draft nào, chỉ cập nhật tabs và clear form
                    updateInvoiceTabs();
                    clearCurrentForm({ keepVouchers: true });
                }
            }

            // Lưu lại state
            triggerAutoSave();
        });

        // Nút hủy thanh toán - chỉ hiển thị khi đang chờ thanh toán chuyển khoản
        safeAddEvent(DOM.btnCancelPayment, 'click', async () => {
            if (!state.lastInvoice || !state.lastInvoice.invoiceId) {
                SafeToast.warning('Không có hóa đơn để hủy thanh toán.');
                return;
            }

            // Confirm trước khi hủy
            const confirmCancel = await showCancelPaymentConfirmModal();
            if (!confirmCancel) {
                return;
            }

            try {
                const response = await fetch(`/pos/api/invoices/${state.lastInvoice.invoiceId}/cancel-payment`, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' }
                });

                const result = await response.json();

                if (result.success) {
                    SafeToast.success(result.message || 'Đã hủy thanh toán. Hóa đơn được chuyển vào danh sách chờ.', 'Hủy thanh toán');

                    // Đóng modal QR nếu đang mở
                    closeAllQRModals();

                    // Ẩn các phần liên quan
                    DOM.receipt.style.display = 'none';
                    DOM.bankQrWrapper.style.display = 'none';
                    DOM.paymentConfirmationStatus.style.display = 'none';

                    // Thêm hóa đơn đã hủy vào danh sách "Hóa đơn chờ"
                    const cancelledInvoice = { ...state.lastInvoice };
                    const cancelledPayload = state.lastPayload ? { ...state.lastPayload } : null;

                    // Đánh dấu hóa đơn này đã bị hủy thanh toán để có thể tiếp tục xử lý
                    cancelledInvoice.paymentCancelled = true;

                    // Thêm vào pending invoices
                    addPendingCompleted(cancelledInvoice, cancelledPayload);

                    // Xóa trạng thái chỉnh sửa và ẩn banner
                    state.editingInvoiceId = null;
                    state.editingInvoiceCode = null;
                    hideEditingBanner();

                    // Reset state
                    state.lastInvoice = null;
                    state.lastPayload = null;

                    // Load lại sản phẩm để cập nhật số lượng (đã được hoàn trả)
                    await loadProducts();

                    // Tạo hóa đơn mới để tiếp tục bán hàng
                    await createNewInvoiceSession();

                    // Lưu state ngay lập tức sau khi hủy thanh toán
                    triggerAutoSave();

                } else {
                    SafeToast.error(result.message || 'Không thể hủy thanh toán', 'Lỗi');
                }
            } catch (error) {
                console.error('Error cancelling payment:', error);
                SafeToast.error('Lỗi khi hủy thanh toán: ' + error.message, 'Lỗi');
            }
        });

        // Nút chỉnh sửa hóa đơn - chỉ hiển thị khi đang chờ thanh toán
        safeAddEvent(DOM.btnEditInvoice, 'click', async () => {
            if (!state.lastInvoice || !state.lastInvoice.invoiceId) {
                SafeToast.warning('Không có hóa đơn để chỉnh sửa.');
                return;
            }

            try {
                // Lấy thông tin hóa đơn để chỉnh sửa
                const response = await fetch(`/pos/api/invoices/${state.lastInvoice.invoiceId}/edit`);
                const result = await response.json();

                if (!result.success) {
                    SafeToast.warning(result.message || 'Không thể chỉnh sửa hóa đơn này');
                    return;
                }

                // Đóng modal QR nếu đang mở
                closeAllQRModals();

                // Load sản phẩm từ hóa đơn vào giỏ hàng
                state.cart = (result.items || []).map(item => ({
                    productDetailId: item.id_product_detail,
                    productName: item.products_name,
                    colorName: item.color_name || '-',
                    sizeName: item.size_name || 'Freesize',
                    price: Number(item.unit_price),
                    qty: Number(item.quantity),
                    stock: Number(item.stock_quantity) + Number(item.quantity), // Cộng lại vì đang bị trừ
                    imageUrl: item.url_name || '/images/default-product.png'
                }));

                // Lưu invoiceId đang chỉnh sửa
                state.editingInvoiceId = state.lastInvoice.invoiceId;
                state.editingInvoiceCode = state.lastInvoice.invoiceCode;

                // Tạo tab mới cho việc chỉnh sửa
                const editDraft = {
                    id: `edit-${Date.now()}-${state.editingInvoiceId}`,
                    label: `Sửa: ${state.editingInvoiceCode}`,
                    createdAt: new Date().toISOString(),
                    cart: [...state.cart],
                    editingInvoiceId: state.editingInvoiceId,
                    editingInvoiceCode: state.editingInvoiceCode,
                    subTotal: 0,
                    voucherDiscount: 0,
                    totalAmount: 0,
                    amountReceived: 0,
                    note: '',
                    paymentMethod: 'bank_transfer',
                    delivery: false,
                    shippingFee: 0
                };

                // Thêm tab mới vào đầu danh sách
                state.invoiceDrafts.unshift(editDraft);
                state.activeInvoiceId = editDraft.id;
                state.activeInvoiceLabel = editDraft.label;

                // Render giỏ hàng
                renderCart();
                updateTotals();
                updateInvoiceTabs();

                // Ẩn các phần liên quan khi chỉnh sửa
                DOM.bankQrWrapper.style.display = 'none';
                DOM.paymentConfirmationStatus.style.display = 'none';

                // Hiển thị banner đang chỉnh sửa
                showEditingBanner();

                // Lưu state ngay lập tức khi tạo tab chỉnh sửa
                triggerAutoSave();

                // Hiển thị thông báo đang chỉnh sửa
                SafeToast.info(`Đang chỉnh sửa hóa đơn ${state.editingInvoiceCode}. Thêm/xóa sản phẩm và nhấn Thanh toán để cập nhật.`, 'Chỉnh sửa hóa đơn');

            } catch (error) {
                console.error('Error loading invoice for edit:', error);
                SafeToast.error('Lỗi khi tải thông tin hóa đơn: ' + error.message, 'Lỗi');
            }
        });

        // Hàm hiển thị modal xác nhận hủy thanh toán
        function showCancelPaymentConfirmModal() {
            return new Promise((resolve) => {
                const modal = document.createElement('div');
                modal.className = 'modal fade';
                modal.innerHTML = `
                    <div class="modal-dialog modal-dialog-centered">
                        <div class="modal-content">
                            <div class="modal-header bg-danger text-white">
                                <h5 class="modal-title">
                                    <i class="bi bi-exclamation-triangle me-2"></i>Xác nhận hủy thanh toán
                                </h5>
                                <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                            </div>
                            <div class="modal-body text-center py-4">
                                <i class="bi bi-x-octagon text-danger" style="font-size: 3rem;"></i>
                                <h5 class="mt-3 mb-2">Bạn có chắc muốn hủy thanh toán?</h5>
                                <p class="text-muted mb-2">Hành động này sẽ:</p>
                                <ul class="text-start text-muted">
                                    <li>Hủy hóa đơn và đánh dấu là "Đã hủy"</li>
                                    <li>Hoàn trả số lượng sản phẩm về kho</li>
                                    <li>Không thể hoàn tác sau khi hủy</li>
                                </ul>
                            </div>
                            <div class="modal-footer justify-content-center">
                                <button type="button" class="btn btn-secondary px-4" data-action="cancel">
                                    <i class="bi bi-arrow-left me-1"></i>Quay lại
                                </button>
                                <button type="button" class="btn btn-danger px-4" data-action="confirm">
                                    <i class="bi bi-x-octagon me-1"></i>Xác nhận hủy
                                </button>
                            </div>
                        </div>
                    </div>
                `;

                document.body.appendChild(modal);
                const bsModal = new bootstrap.Modal(modal);

                modal.addEventListener('click', (e) => {
                    const action = e.target.closest('[data-action]')?.dataset.action;
                    if (action === 'confirm') {
                        bsModal.hide();
                        resolve(true);
                    } else if (action === 'cancel') {
                        bsModal.hide();
                        resolve(false);
                    }
                });

                modal.addEventListener('hidden.bs.modal', () => {
                    document.body.removeChild(modal);
                });

                bsModal.show();
            });
        }

        safeAddEvent(DOM.btnNewInvoice, 'click', async () => {
            // ANTI-SPAM: Throttle cho tạo hóa đơn mới
            if (!antiSpam.canExecute('createNewInvoice', 500)) {
                return;
            }

            // Kiểm tra nếu đang chỉnh sửa hóa đơn, cảnh báo người dùng
            if (state.editingInvoiceId) {
                const confirmCreate = confirm(`Bạn đang chỉnh sửa hóa đơn ${state.editingInvoiceCode}. Nếu tạo hóa đơn mới, các thay đổi sẽ KHÔNG được lưu. Bạn có muốn tiếp tục?`);
                if (!confirmCreate) {
                    return;
                }
                // Xóa tab chỉnh sửa và reset state
                const editTabIndex = state.invoiceDrafts.findIndex(d => d.id === state.activeInvoiceId && d.editingInvoiceId);
                if (editTabIndex >= 0) {
                    state.invoiceDrafts.splice(editTabIndex, 1);
                }
                state.editingInvoiceId = null;
                state.editingInvoiceCode = null;
                hideEditingBanner();
            }

            // Chỉ hiện confirm nếu đang có hóa đơn active VÀ có sản phẩm trong giỏ VÀ không phải tab edit
            if (state.activeInvoiceId && state.cart.length > 0 && !state.activeInvoiceId.startsWith('edit-')) {
                const confirmCreate = confirm('Giỏ hàng hiện có sản phẩm. Hệ thống sẽ lưu lại hóa đơn hiện tại trước khi tạo hóa đơn mới. Bạn có muốn tiếp tục?');
                if (!confirmCreate) {
                    return;
                }
            }
            await createNewInvoiceSession();
        });

        safeAddEvent(DOM.btnNewInvoicePost, 'click', async () => {
            // ANTI-SPAM: Throttle cho tạo hóa đơn mới sau thanh toán
            if (!antiSpam.canExecute('createNewInvoice', 500)) {
                return;
            }
            await createNewInvoiceSession();
        });

        safeAddEvent(DOM.btnHoldInvoice, 'click', async () => {
            // Kiểm tra nếu nút đã bị disable thì không cho thực thi
            if (DOM.btnHoldInvoice.disabled) {
                SafeToast.warning('Không thể đưa hóa đơn vào chờ lúc này.');
                return;
            }
            if (state.cart.length) {
                const draft = captureDraft();
                addPendingDraft(draft);
                SafeToast.success('Đã đưa hóa đơn vào danh sách chờ.');

                // KHÔNG tự động tạo hóa đơn mới, chỉ chuyển sang tab khác nếu có
                if (state.invoiceDrafts.length > 0) {
                    await restoreDraft(state.invoiceDrafts[0]);
                } else {
                    // Nếu không còn hóa đơn nào, clear form
                    clearCurrentForm({ keepVouchers: true });
                    updateInvoiceTabs();
                }
                return;
            }
            if (state.lastInvoice && state.lastPayload) {
                // Kiểm tra nếu hóa đơn đã được xác nhận thanh toán
                if (state.lastInvoice.status === 'confirmed') {
                    SafeToast.warning('Hóa đơn đã được xác nhận thanh toán. Không thể đưa vào hóa đơn chờ.');
                    return;
                }

                // Kiểm tra nếu đang ở tab completed (đang chờ xác nhận)
                if (state.activeInvoiceId && state.activeInvoiceId.startsWith('completed-')) {
                    SafeToast.warning('Hóa đơn đang chờ xác nhận thanh toán. Không thể đưa vào hóa đơn chờ.');
                    return;
                }

                if (addPendingCompleted(state.lastInvoice, state.lastPayload)) {
                    SafeToast.success('Đã đưa hóa đơn vào danh sách chờ.');
                } else {
                    SafeToast.warning('Hóa đơn này đã nằm trong danh sách chờ.');
                }
                return;
            }
            SafeToast.warning('Chưa có hóa đơn nào để đưa vào chờ.');
        });

        safeAddEvent(DOM.btnHoldInvoicePost, 'click', async () => {
            // Kiểm tra nếu nút đã bị disable thì không cho thực thi
            if (DOM.btnHoldInvoicePost && DOM.btnHoldInvoicePost.disabled) {
                SafeToast.warning('Không thể đưa hóa đơn vào chờ lúc này.');
                return;
            }
            if (state.lastInvoice && state.lastPayload) {
                // Kiểm tra nếu hóa đơn đã được xác nhận thanh toán
                if (state.lastInvoice.status === 'confirmed') {
                    alert('Hóa đơn đã được xác nhận thanh toán. Không thể đưa vào hóa đơn chờ.');
                    return;
                }

                // Kiểm tra nếu đang ở tab completed (đang chờ xác nhận)
                if (state.activeInvoiceId && state.activeInvoiceId.startsWith('completed-')) {
                    alert('Hóa đơn đang chờ xác nhận thanh toán. Không thể đưa vào hóa đơn chờ.');
                    return;
                }

                if (addPendingCompleted(state.lastInvoice, state.lastPayload)) {
                    alert('Đã đưa hóa đơn vào danh sách chờ.');
                    await createNewInvoiceSession();
                } else {
                    alert('Hóa đơn này đã nằm trong danh sách chờ.');
                }
            }
        });

        safeAddEvent(DOM.btnViewPending, 'click', () => {
            console.log('Opening pending invoice modal, current pending count:', state.pendingInvoices.length);
            state.pendingInvoices.forEach((entry, idx) => {
                console.log(`  [${idx}] type=${entry.type}, label=${entry.type === 'draft' ? entry.draft.label : entry.pendingLabel}`);
            });
            upsertActiveDraftFromForm();
            renderPendingInvoices();
            modals.pending.show();
        });

        safeAddEvent(DOM.btnViewPendingPost, 'click', () => {
            upsertActiveDraftFromForm();
            renderPendingInvoices();
            modals.pending.show();
        });

        // QR Payment (Sepay) - Tạo mã QR chuyển khoản
        async function createQRPayment(invoiceId, amount) {
            try {
                // Get invoice code for Sepay payment
                const invoiceRes = await fetch(`/pos/api/payments/${invoiceId}`);
                if (!invoiceRes.ok) {
                    throw new Error('Không thể lấy thông tin hóa đơn');
                }
                const invoiceData = await invoiceRes.json();
                const invoiceCode = invoiceData.invoiceCode;

                // Generate Sepay QR code
                const res = await fetch('/pos/api/payments/sepay/qr/generate', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                    body: `invoiceId=${invoiceId}&amount=${amount}&invoiceCode=${invoiceCode}`
                });

                if (!res.ok) {
                    throw new Error('Lỗi server khi tạo mã QR Sepay');
                }

                const result = await res.json();

                if (result.qrCodeUrl) {
                    showSepayQRModal(result, invoiceId, invoiceCode);
                } else {
                    throw new Error(result.message || 'Không thể tạo mã QR Sepay');
                }
            } catch (error) {
                console.error('Sepay QR payment error:', error);
                SafeToast.error(error.message || 'Lỗi tạo mã QR Sepay');
            }
        }

        // Sepay QR Modal with automatic payment checking
        function showSepayQRModal(paymentData, invoiceId, invoiceCode) {
            console.log('🎬 showSepayQRModal called with:', { paymentData, invoiceId, invoiceCode });

            // Use invoiceCode from paymentData if available, fallback to parameter
            const displayInvoiceCode = paymentData.invoiceCode || invoiceCode;
            const displayAmount = paymentData.amount;

            console.log('📝 Creating modal with:', { displayInvoiceCode, displayAmount, qrUrl: paymentData.qrCodeUrl });

            const modal = document.createElement('div');
            modal.className = 'modal fade';
            modal.id = 'sepayQRModal'; // Thêm ID để sepay-checker.js có thể đóng modal
            modal.innerHTML = `
                <div class="modal-dialog modal-lg">
                    <div class="modal-content">
                        <div class="modal-header bg-primary text-white">
                            <h5 class="modal-title">
                                <i class="bi bi-qr-code me-2"></i>Quét mã QR để thanh toán
                            </h5>
                            <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                        </div>
                        <div class="modal-body text-center">
                            <div class="mb-3">
                                <img src="${paymentData.qrCodeUrl}" alt="QR Code" class="img-fluid shadow rounded" style="max-width: 350px;">
                            </div>
                            
                            <div class="card mb-3">
                                <div class="card-body">
                                    <h6 class="card-title fw-bold mb-3">Thông tin chuyển khoản</h6>
                                    <div class="row text-start">
                                        <div class="col-md-6 mb-2">
                                            <small class="text-muted">Ngân hàng:</small>
                                            <div class="fw-bold">${paymentData.bankInfo?.bankName || 'MB Bank'}</div>
                                        </div>
                                        <div class="col-md-6 mb-2">
                                            <small class="text-muted">Số tài khoản:</small>
                                            <div class="fw-bold">${paymentData.bankInfo?.accountNumber || ''}</div>
                                        </div>
                                        <div class="col-md-6 mb-2">
                                            <small class="text-muted">Tên tài khoản:</small>
                                            <div class="fw-bold">${paymentData.bankInfo?.accountName || ''}</div>
                                        </div>
                                        <div class="col-md-6 mb-2">
                                            <small class="text-muted">Số tiền:</small>
                                            <div class="fw-bold text-primary">${displayAmount ? fmt(displayAmount) : 'N/A'}</div>
                                        </div>
                                        <div class="col-12 mb-2">
                                            <small class="text-muted">Nội dung chuyển khoản:</small>
                                            <div class="fw-bold text-danger">${displayInvoiceCode || 'N/A'}</div>
                                        </div>
                                    </div>
                                </div>
                            </div>
                            
                            <div class="alert alert-info">
                                <i class="bi bi-info-circle me-2"></i>
                                <strong>Hướng dẫn:</strong>
                                <ol class="text-start mb-0 mt-2">
                                    <li>Mở ứng dụng ngân hàng trên điện thoại</li>
                                    <li>Chọn tính năng quét mã QR</li>
                                    <li>Quét mã QR trên màn hình</li>
                                    <li>Kiểm tra thông tin và hoàn tất chuyển khoản</li>
                                </ol>
                            </div>
                            
                            <div class="alert alert-success" style="display: none;" id="sepayCheckingStatus">
                                <div class="spinner-border spinner-border-sm me-2" role="status"></div>
                                Đang chờ xác nhận thanh toán...
                            </div>
                        </div>
                        <div class="modal-footer">
                            <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Đóng</button>
                        </div>
                    </div>
                </div>
            `;

            document.body.appendChild(modal);
            console.log('✅ Modal element appended to body');

            const bsModal = new bootstrap.Modal(modal);
            console.log('✅ Bootstrap Modal instance created');

            // Initialize Sepay payment checker (if available)
            let sepayChecker = null;
            if (typeof SepayPaymentChecker !== 'undefined') {
                sepayChecker = new SepayPaymentChecker();

                // ⭐ Lưu modal instance vào checker để có thể đóng sau
                sepayChecker.setModalInstance(bsModal);

                // Show checking status
                modal.querySelector('#sepayCheckingStatus').style.display = 'block';

                // Start checking payment status every 3 seconds
                sepayChecker.startChecking(invoiceId, 3);
            } else {
                console.warn('⚠️ SepayPaymentChecker not available - manual payment confirmation required');
                // Hide checking status if checker not available
                const statusEl = modal.querySelector('#sepayCheckingStatus');
                if (statusEl) statusEl.style.display = 'none';
            }

            // Xác nhận trước khi đóng modal QR
            let isClosingConfirmed = false;
            let isPaymentSuccess = false; // Flag đánh dấu thanh toán thành công

            // Lắng nghe sự kiện thanh toán thành công từ sepay-checker
            window.addEventListener('sepay-payment-success', () => {
                isPaymentSuccess = true;
                isClosingConfirmed = true; // Cho phép đóng modal không cần confirm
            }, { once: true });

            modal.addEventListener('hide.bs.modal', (e) => {
                // Bỏ qua xử lý nếu thanh toán đã thành công
                if (isPaymentSuccess) {
                    return; // Cho phép đóng modal bình thường, không xóa hóa đơn
                }

                // Nếu đang có hóa đơn chờ thanh toán chuyển khoản và chưa thanh toán
                if (state.lastInvoice && state.lastInvoice.paymentMethod === 'bank_transfer' && state.lastInvoice.status !== 'confirmed') {
                    // Nếu chưa xác nhận đóng, hiển thị confirm
                    if (!isClosingConfirmed) {
                        e.preventDefault();

                        // Hiển thị confirm dialog
                        const choice = confirm(
                            'Hóa đơn chưa được thanh toán!\n\n' +
                            '⚠️ Chọn OK: Xóa hóa đơn và hoàn trả sản phẩm vào kho\n' +
                            '⚠️ Chọn Cancel: Giữ lại modal QR để tiếp tục thanh toán'
                        );

                        if (choice) {
                            isClosingConfirmed = true;
                            // Đóng modal lại (sẽ trigger hide.bs.modal lần nữa với isClosingConfirmed = true)
                            bsModal.hide();
                        }
                        return;
                    }

                    // Đã xác nhận đóng -> Xóa hóa đơn
                    if (state.lastInvoice && state.lastInvoice.invoiceId) {
                        fetch(`/pos/api/invoices/${state.lastInvoice.invoiceId}`, {
                            method: 'DELETE',
                            headers: { 'Content-Type': 'application/json' }
                        }).then(res => res.json()).then(result => {
                            if (result.success) {
                                SafeToast.success('Đã xóa hóa đơn và hoàn trả sản phẩm vào kho', 'Xóa hóa đơn');
                                // Load lại sản phẩm để cập nhật số lượng
                                loadProducts();
                            } else {
                                SafeToast.error(result.message || 'Lỗi khi xóa hóa đơn', 'Lỗi');
                            }
                        }).catch(err => {
                            console.error('Error deleting invoice:', err);
                            SafeToast.error('Lỗi khi xóa hóa đơn', 'Lỗi');
                        });

                        // Ẩn các phần liên quan
                        if (DOM.receipt) DOM.receipt.style.display = 'none';
                        if (DOM.bankQrWrapper) DOM.bankQrWrapper.style.display = 'none';
                        if (DOM.paymentConfirmationStatus) DOM.paymentConfirmationStatus.style.display = 'none';

                        // Reset state
                        state.lastInvoice = null;
                        state.lastPayload = null;
                    }
                }
            });

            // Stop checking when modal is closed
            modal.addEventListener('hidden.bs.modal', () => {
                console.log('🔴 Modal hidden event triggered');
                if (sepayChecker) {
                    sepayChecker.stopChecking();
                }
                document.body.removeChild(modal);
                isClosingConfirmed = false; // Reset flag
            });

            console.log('🚀 Showing modal...');
            bsModal.show();
            console.log('✅ Modal show() called');
        }

        /**
         * Hiển thị trạng thái chỉnh sửa (không cần banner, chỉ update tab)
         */
        function showEditingBanner() {
            // Không cần banner, tab đã hiển thị trạng thái chỉnh sửa
            console.log('📝 Tab chỉnh sửa đang active cho:', state.editingInvoiceCode);
        }

        /**
         * Ẩn trạng thái chỉnh sửa (không cần banner)
         */
        function hideEditingBanner() {
            // Không cần banner
            console.log('📝 Tắt trạng thái chỉnh sửa');
        }

        /**
         * Hủy chế độ chỉnh sửa hóa đơn
         */
        async function cancelEditingMode() {
            if (state.editingInvoiceId) {
                console.log('📝 Hủy chế độ chỉnh sửa hóa đơn:', state.editingInvoiceCode);

                // Xóa tab chỉnh sửa khỏi danh sách
                const editTabIndex = state.invoiceDrafts.findIndex(d => d.id === state.activeInvoiceId && d.editingInvoiceId);
                if (editTabIndex >= 0) {
                    state.invoiceDrafts.splice(editTabIndex, 1);
                }

                state.editingInvoiceId = null;
                state.editingInvoiceCode = null;
                hideEditingBanner();

                // Chuyển sang tab khác hoặc tạo mới
                if (state.invoiceDrafts.length > 0) {
                    await restoreDraft(state.invoiceDrafts[0]);
                } else {
                    await createNewInvoiceSession();
                }

                SafeToast.info('Đã hủy chế độ chỉnh sửa hóa đơn.', 'Thông báo');
            }
        }

        /**
         * Đóng tất cả modal QR code đang mở
         */
        function closeAllQRModals() {
            try {
                // Tìm tất cả các modal QR có thể đang mở
                const modalSelectors = ['#sepayQRModal', '#qrCodeModal', '.modal.show'];

                modalSelectors.forEach(selector => {
                    const modals = document.querySelectorAll(selector);
                    modals.forEach(modal => {
                        const bsModal = bootstrap.Modal.getInstance(modal);
                        if (bsModal) {
                            bsModal.hide();
                            console.log('✅ Đã đóng modal:', selector);
                        }
                    });
                });

                // Force remove all backdrops
                const backdrops = document.querySelectorAll('.modal-backdrop');
                backdrops.forEach(backdrop => backdrop.remove());

                // Reset body styles
                document.body.classList.remove('modal-open');
                document.body.style.overflow = '';
                document.body.style.paddingRight = '';

                console.log('✅ Đã đóng tất cả modal QR');
            } catch (error) {
                console.error('❌ Lỗi khi đóng modal QR:', error);
            }
        }

        /**
         * Hiển thị popup thanh toán thành công
         */
        function showPaymentSuccessPopup(invoiceCode, paymentMethod = 'cash') {
            // Tạo overlay
            const overlay = document.createElement('div');
            overlay.className = 'payment-success-overlay';
            overlay.style.cssText = `
                position: fixed;
                top: 0;
                left: 0;
                width: 100%;
                height: 100%;
                background: rgba(0, 0, 0, 0.8);
                display: flex;
                align-items: center;
                justify-content: center;
                z-index: 9999;
                animation: fadeIn 0.4s ease-out;
                backdrop-filter: blur(5px);
            `;

            // Tạo popup
            const popup = document.createElement('div');
            popup.className = 'payment-success-popup';
            popup.style.cssText = `
                background: linear-gradient(135deg, #ffffff 0%, #f8f9fa 100%);
                padding: 50px 40px;
                border-radius: 20px;
                text-align: center;
                max-width: 450px;
                width: 90%;
                box-shadow: 0 20px 60px rgba(0,0,0,0.3);
                animation: popupBounce 0.6s cubic-bezier(0.68, -0.55, 0.265, 1.55);
                position: relative;
                overflow: hidden;
            `;

            // Lấy tên phương thức thanh toán
            const paymentMethodNames = {
                'bank_transfer': 'Chuyển khoản ngân hàng',
                'cash': 'Tiền mặt',
                'vnpay': 'VNPay',
                'momo': 'MoMo'
            };
            const methodName = paymentMethodNames[paymentMethod] || paymentMethod;

            popup.innerHTML = `
                <div class="success-checkmark" style="margin: 0 auto 25px;">
                    <div class="check-icon" style="
                        width: 80px;
                        height: 80px;
                        margin: 0 auto;
                        border-radius: 50%;
                        background: linear-gradient(135deg, #4CAF50 0%, #45a049 100%);
                        display: flex;
                        align-items: center;
                        justify-content: center;
                        animation: scaleIn 0.5s cubic-bezier(0.68, -0.55, 0.265, 1.55) 0.2s both;
                        box-shadow: 0 5px 20px rgba(76, 175, 80, 0.4);
                    ">
                        <svg width="45" height="45" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" style="animation: checkDraw 0.5s ease-in 0.4s both;">
                            <polyline points="20 6 9 17 4 12"></polyline>
                        </svg>
                    </div>
                </div>
                <h2 style="
                    color: #2d3748;
                    margin-bottom: 20px;
                    font-size: 32px;
                    font-weight: 700;
                    animation: slideUp 0.5s ease-out 0.3s both;
                    text-shadow: 0 2px 4px rgba(0,0,0,0.1);
                ">
                    Thanh Toán Thành Công!
                </h2>
                <div style="
                    background: linear-gradient(135deg, #e8f5e9 0%, #c8e6c9 100%);
                    padding: 20px;
                    border-radius: 12px;
                    margin: 20px 0;
                    animation: slideUp 0.5s ease-out 0.4s both;
                    border: 2px solid #4CAF50;
                ">
                    <p style="font-size: 14px; color: #4CAF50; margin-bottom: 8px; font-weight: 600;">
                        MÃ HÓA ĐƠN
                    </p>
                    <p style="font-size: 24px; color: #2d3748; font-weight: 700; margin: 0; letter-spacing: 1px;">
                        ${invoiceCode}
                    </p>
                </div>
                <div style="
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    gap: 10px;
                    padding: 15px;
                    background: #f7fafc;
                    border-radius: 10px;
                    animation: slideUp 0.5s ease-out 0.5s both;
                ">
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#4CAF50" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                        <rect x="1" y="4" width="22" height="16" rx="2" ry="2"></rect>
                        <line x1="1" y1="10" x2="23" y2="10"></line>
                    </svg>
                    <span style="font-size: 16px; color: #4a5568; font-weight: 600;">
                        ${methodName}
                    </span>
                </div>
                <div class="confetti-container" style="
                    position: absolute;
                    top: 0;
                    left: 0;
                    width: 100%;
                    height: 100%;
                    pointer-events: none;
                    overflow: hidden;
                "></div>
            `;

            overlay.appendChild(popup);
            document.body.appendChild(overlay);

            // Thêm hiệu ứng confetti
            createConfetti(popup.querySelector('.confetti-container'));

            // Thêm CSS animations nếu chưa có
            if (!document.getElementById('payment-success-animations')) {
                const style = document.createElement('style');
                style.id = 'payment-success-animations';
                style.textContent = `
                    @keyframes fadeIn {
                        from { opacity: 0; }
                        to { opacity: 1; }
                    }
                    @keyframes popupBounce {
                        0% { 
                            transform: scale(0.3) translateY(-100px);
                            opacity: 0;
                        }
                        50% {
                            transform: scale(1.05) translateY(0);
                        }
                        70% {
                            transform: scale(0.95);
                        }
                        100% { 
                            transform: scale(1);
                            opacity: 1;
                        }
                    }
                    @keyframes scaleIn {
                        from { 
                            transform: scale(0);
                            opacity: 0;
                        }
                        to { 
                            transform: scale(1);
                            opacity: 1;
                        }
                    }
                    @keyframes checkDraw {
                        0% {
                            stroke-dasharray: 0 100;
                        }
                        100% {
                            stroke-dasharray: 100 100;
                        }
                    }
                    @keyframes slideUp {
                        from { 
                            transform: translateY(20px);
                            opacity: 0;
                        }
                        to { 
                            transform: translateY(0);
                            opacity: 1;
                        }
                    }
                    @keyframes fadeOut {
                        from { opacity: 1; }
                        to { opacity: 0; }
                    }
                    @keyframes confettiFall {
                        0% {
                            transform: translateY(-100%) rotate(0deg);
                            opacity: 1;
                        }
                        100% {
                            transform: translateY(500px) rotate(720deg);
                            opacity: 0;
                        }
                    }
                `;
                document.head.appendChild(style);
            }

            // Cho phép click overlay để đóng
            overlay.addEventListener('click', (e) => {
                if (e.target === overlay) {
                    overlay.style.animation = 'fadeOut 0.3s';
                    setTimeout(() => overlay.remove(), 300);
                }
            });

            // Tự động đóng sau 6 giây
            setTimeout(() => {
                if (document.body.contains(overlay)) {
                    overlay.style.animation = 'fadeOut 0.3s';
                    setTimeout(() => overlay.remove(), 300);
                }
            }, 6000);
        }

        function createConfetti(container) {
            const colors = ['#4CAF50', '#45a049', '#66BB6A', '#81C784', '#FFD700', '#FFA500'];
            const confettiCount = 30;

            for (let i = 0; i < confettiCount; i++) {
                const confetti = document.createElement('div');
                const color = colors[Math.floor(Math.random() * colors.length)];
                const left = Math.random() * 100;
                const delay = Math.random() * 0.5;
                const duration = 2 + Math.random() * 1;

                confetti.style.cssText = `
                    position: absolute;
                    width: 8px;
                    height: 8px;
                    background: ${color};
                    top: -10px;
                    left: ${left}%;
                    opacity: 0;
                    border-radius: 50%;
                    animation: confettiFall ${duration}s linear ${delay}s;
                `;

                container.appendChild(confetti);

                // Xóa confetti sau khi animation kết thúc
                setTimeout(() => confetti.remove(), (duration + delay) * 1000);
            }
        }

        /**
         * Hiển thị modal QR code từ dữ liệu invoice (cho thanh toán kết hợp hoặc bank_transfer)
         */
        async function showQRModalFromInvoice(invoice, bankAmount = null) {
            console.log('🎯 showQRModalFromInvoice called with:', { invoice, bankAmount });

            if (!invoice.qrCodeUrl) {
                console.error('❌ No QR code URL in invoice response');
                console.error('Invoice object:', invoice);
                SafeToast.error('Không thể tạo mã QR thanh toán. Vui lòng thử lại!');
                return;
            }

            const displayAmount = bankAmount || invoice.totalAmount || invoice.bankAmount;
            const displayInvoiceCode = invoice.invoiceCode;

            console.log('📊 Display info:', { displayAmount, displayInvoiceCode, qrCodeUrl: invoice.qrCodeUrl });

            // Lấy thông tin ngân hàng từ API
            let bankInfo = null;
            try {
                const bankInfoRes = await fetch('/pos/api/payments/sepay/bank-info');
                if (bankInfoRes.ok) {
                    bankInfo = await bankInfoRes.json();
                }
            } catch (e) {
                console.warn('Could not fetch bank info:', e);
            }

            // Tạo paymentData object tương tự như từ API
            const paymentData = {
                qrCodeUrl: invoice.qrCodeUrl,
                invoiceCode: displayInvoiceCode,
                amount: displayAmount,
                bankInfo: bankInfo || {
                    bankName: 'MB Bank',
                    accountNumber: '',
                    accountName: ''
                }
            };

            console.log('✅ Calling showSepayQRModal with:', paymentData);
            showSepayQRModal(paymentData, invoice.invoiceId, displayInvoiceCode);
        }

        function showPaymentInstructionModal(paymentType, message) {
            const modal = document.createElement('div');
            modal.className = 'modal fade';
            modal.innerHTML = `
                <div class="modal-dialog">
                    <div class="modal-content">
                        <div class="modal-header">
                            <h5 class="modal-title">Thanh toán ${paymentType}</h5>
                            <button type="button" class="btn-close" data-bs-dismiss="modal"></button>
                        </div>
                        <div class="modal-body">
                            <div class="alert alert-info">
                                <i class="fas fa-info-circle"></i> ${message}
                            </div>
                            <p>Hệ thống sẽ tự động cập nhật trạng thái thanh toán khi giao dịch hoàn tất.</p>
                        </div>
                        <div class="modal-footer">
                            <button type="button" class="btn btn-primary" data-bs-dismiss="modal">Đã hiểu</button>
                        </div>
                    </div>
                </div>
            `;

            document.body.appendChild(modal);
            const bsModal = new bootstrap.Modal(modal);

            modal.addEventListener('hidden.bs.modal', () => {
                document.body.removeChild(modal);
            });

            bsModal.show();
        }

        // Quick amount buttons functionality
        function getTotalAmount() {
            const subTotal = state.cart.reduce((sum, item) => sum + (item.price * item.quantity), 0);
            const voucherDiscount = state.voucherDiscount || 0;
            const shippingFee = state.shippingFee || 0;
            return Math.max(subTotal - voucherDiscount + shippingFee, 0);
        }

        function initQuickAmountButtons() {
            const quickAmountButtons = document.querySelectorAll('.quick-amount');
            const quickAmountContainer = document.querySelector('.quick-amount-buttons .d-flex');

            // Tạo nút "Đặt lại" nếu chưa có
            let resetButton = document.getElementById('btnResetAmount');
            if (!resetButton && quickAmountContainer) {
                resetButton = document.createElement('button');
                resetButton.type = 'button';
                resetButton.id = 'btnResetAmount';
                resetButton.className = 'btn btn-outline-danger btn-sm quick-reset';
                resetButton.innerHTML = '<i class="bi bi-arrow-counterclockwise me-1"></i>Đặt lại';
                quickAmountContainer.appendChild(resetButton);
            }

            // Tạo nút "Đủ tiền" nếu chưa có - đặt cạnh nút "Đặt lại"
            let exactButton = document.getElementById('btnExactAmount');
            if (!exactButton && quickAmountContainer) {
                exactButton = document.createElement('button');
                exactButton.type = 'button';
                exactButton.id = 'btnExactAmount';
                exactButton.className = 'btn btn-success btn-sm quick-exact';
                exactButton.innerHTML = '<i class="bi bi-check-circle me-1"></i>Đủ tiền';
                exactButton.title = 'Điền đúng số tiền cần thanh toán';
                quickAmountContainer.appendChild(exactButton); // Thêm vào cuối, cạnh nút Đặt lại
            }

            // Event listener cho nút "Đặt lại"
            if (resetButton) {
                resetButton.addEventListener('click', (e) => {
                    e.preventDefault();
                    // Reset về 0
                    DOM.amountReceived.value = '0';
                    DOM.amountReceived.dispatchEvent(new Event('input'));

                    // Remove active class từ tất cả quick amount buttons
                    quickAmountButtons.forEach(b => b.classList.remove('active'));

                    // Focus vào input để người dùng có thể nhập tiếp
                    setTimeout(() => {
                        DOM.amountReceived.focus();
                        DOM.amountReceived.select();
                    }, 100);
                });
            }

            // Event listener cho nút "Đủ tiền"
            if (exactButton) {
                exactButton.addEventListener('click', (e) => {
                    e.preventDefault();
                    // Lấy tổng tiền cần thanh toán
                    const grandTotal = computeGrandTotal();
                    DOM.amountReceived.value = currency.format(grandTotal);
                    DOM.amountReceived.dispatchEvent(new Event('input'));
                    updateTotals();
                    SafeToast.success(`Đã điền ${fmt(grandTotal)}`, 'Đủ tiền');
                });
            }

            // Quick amount buttons - cộng dồn khi click nhiều lần
            quickAmountButtons.forEach(btn => {
                btn.addEventListener('click', (e) => {
                    e.preventDefault();
                    const amount = parseInt(btn.dataset.amount);

                    // Cộng dồn số tiền thay vì ghi đè
                    const currentAmount = parseInt(DOM.amountReceived.value.replace(/,/g, '')) || 0;
                    const newAmount = currentAmount + amount;

                    // Update giá trị
                    DOM.amountReceived.value = newAmount;
                    DOM.amountReceived.dispatchEvent(new Event('input'));

                    // Remove active class from all buttons (vì giá trị đã thay đổi)
                    quickAmountButtons.forEach(b => b.classList.remove('active'));
                });
            });

            // Remove active class when manually typing
            DOM.amountReceived.addEventListener('input', () => {
                // Chỉ xử lý active button, KHÔNG format số để tránh xung đột với bộ gõ tiếng Việt
                const currentValue = parseInt(DOM.amountReceived.value.replace(/,/g, '')) || 0;

                // Nếu giá trị là 0, remove active từ tất cả buttons
                if (currentValue === 0) {
                    quickAmountButtons.forEach(btn => btn.classList.remove('active'));
                    return;
                }

                // Kiểm tra xem giá trị hiện tại có khớp với một button nào không
                let hasActiveButton = false;
                quickAmountButtons.forEach(btn => {
                    const buttonAmount = parseInt(btn.dataset.amount);
                    if (currentValue === buttonAmount) {
                        btn.classList.add('active');
                        hasActiveButton = true;
                    } else {
                        btn.classList.remove('active');
                    }
                });
            });

            // Format số khi người dùng rời khỏi ô input (blur) để tránh xung đột với bộ gõ
            DOM.amountReceived.addEventListener('blur', () => {
                let value = DOM.amountReceived.value.replace(/,/g, '').replace(/\D/g, ''); // Xóa dấu phẩy và ký tự không phải số
                if (value) {
                    const numValue = parseInt(value) || 0;
                    DOM.amountReceived.value = currency.format(numValue);
                } else {
                    DOM.amountReceived.value = '0';
                }
            });

            // Cho phép người dùng xóa hết để nhập lại
            DOM.amountReceived.addEventListener('focus', () => {
                if (DOM.amountReceived.value && DOM.amountReceived.value !== '0') {
                    // Xóa format khi focus để dễ chỉnh sửa
                    const rawValue = DOM.amountReceived.value.replace(/,/g, '');
                    DOM.amountReceived.value = rawValue;
                    // Select all để dễ gõ đè
                    setTimeout(() => {
                        DOM.amountReceived.select();
                    }, 0);
                }
            });
        }

        // =============== DRAFT PERSISTENCE FUNCTIONS ===============

        async function saveDraftToServer(draft) {
            try {
                const response = await fetch('/pos/api/drafts/save', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json'
                    },
                    body: JSON.stringify({
                        draftId: draft.id,
                        draftName: draft.name,
                        draftData: draft
                    })
                });

                if (!response.ok) {
                    throw new Error('Failed to save draft');
                }

                const result = await response.json();
                console.log('Draft saved to server:', result);
                return result;
            } catch (error) {
                console.error('Error saving draft to server:', error);
                // Continue with local storage as fallback
                return null;
            }
        }

        async function loadDraftsFromServer() {
            // DISABLED: draft API not available
            console.log('Draft API disabled - using local storage only');
            return [];
        }

        async function deleteDraftFromServer(draftId) {
            // DISABLED: draft API not available
            console.log('Draft API disabled - cannot delete from server:', draftId);
            return null;
        }

        async function saveDraftWithPersistence(draft) {
            updateDraft(draft);
            updateInvoiceTabs();
            await saveDraftToServer(draft);
        }

        // ===== LƯU VÀ KHÔI PHỤC TRẠNG THÁI POS =====
        function saveCurrentState() {
            // Sử dụng saveToLocalStorage thống nhất với AUTO_SAVE_KEY
            saveToLocalStorage();
        }

        function restoreState() {
            try {
                // Sử dụng loadFromLocalStorage để khôi phục tất cả state từ AUTO_SAVE_KEY
                const hasAutoSaveData = loadFromLocalStorage();

                // Xóa posState cũ nếu có (đã migrate sang AUTO_SAVE_KEY)
                const oldPosState = localStorage.getItem('posState');
                if (oldPosState) {
                    console.log('🗑️ Removing old posState key, using AUTO_SAVE_KEY instead');
                    localStorage.removeItem('posState');
                }

                console.log('✅ POS state restored, hasAutoSaveData:', hasAutoSaveData);
                return hasAutoSaveData || state.invoiceDrafts.length > 0;
            } catch (e) {
                console.error('❌ Failed to restore POS state:', e);
                return false;
            }
        }

        // Save state before navigating away
        window.addEventListener('beforeunload', () => {
            if (state.invoiceStarted) {
                saveCurrentState();
            }
        });

        // Auto-save state periodically when working
        setInterval(() => {
            if (state.invoiceStarted && state.cart.length > 0) {
                saveCurrentState();
            }
        }, 30000); // Save every 30 seconds if there's active work

        initQuickAmountButtons();

        // Restore state if available
        const stateRestored = restoreState();

        // Load drafts from server on startup
        loadDraftsFromServer().then(async () => {
            updateInvoiceTabs();

            // TỰ ĐỘNG HIỂN THỊ WORKSPACE VÀ LOAD SẢN PHẨM KHI VÀO TRANG
            // Không cần nhấn "Tạo hóa đơn" nữa
            state.invoiceStarted = true;
            DOM.startPanel.style.display = 'none';
            DOM.workspace.style.display = 'block';

            // Load sản phẩm ngay khi vào trang
            // Không load voucher ngay, chỉ load khi có sản phẩm trong giỏ hàng
            await loadProducts();
            // await loadVouchers(); // Chỉ load khi có sản phẩm

            // If state was restored and has drafts, restore them
            if (stateRestored && state.invoiceDrafts.length > 0) {
                renderCart();
                updateTotals();
                updateInvoiceTabs();
                renderPendingInvoices(); // Hiển thị danh sách hóa đơn chờ

                // Restore customer selection
                if (state.selectedCustomer) {
                    DOM.selectedCustomerId.value = state.selectedCustomer.customerId;
                    DOM.selectedCustomerInfo.textContent = `✓ ${state.selectedCustomer.name} - ${state.selectedCustomer.phone}`;
                    DOM.selectedCustomerInfo.style.display = 'block';
                }

                // Restore voucher selection
                if (state.selectedVoucher) {
                    DOM.voucherSelect.value = state.selectedVoucher.voucherId;
                }

                // Khôi phục hóa đơn đang active hoặc hóa đơn đầu tiên
                if (state.activeInvoiceId) {
                    const activeDraft = state.invoiceDrafts.find(d => d.id === state.activeInvoiceId);
                    if (activeDraft) {
                        await restoreDraft(activeDraft);
                    } else if (state.invoiceDrafts.length > 0) {
                        await restoreDraft(state.invoiceDrafts[0]);
                    }
                } else if (state.invoiceDrafts.length > 0) {
                    await restoreDraft(state.invoiceDrafts[0]);
                }

                // Thông báo số hóa đơn được khôi phục
                const pendingCount = state.pendingInvoices.length;
                const draftCount = state.invoiceDrafts.length;
                let message = `Đã khôi phục ${draftCount} hóa đơn`;
                if (pendingCount > 0) {
                    message += ` và ${pendingCount} hóa đơn chờ`;
                }
                SafeToast.info(message, 'Phục hồi dữ liệu', { duration: 3000 });
            } else {
                // KHÔNG tự động tạo hóa đơn - người dùng phải tạo thủ công bằng F2 hoặc nút "Tạo hóa đơn"
                // Hiển thị danh sách hóa đơn chờ (nếu có từ lần trước)
                renderPendingInvoices();
                updateInvoiceTabs();

                // Thông báo nếu có hóa đơn chờ
                if (state.pendingInvoices.length > 0) {
                    SafeToast.info(
                        `Có ${state.pendingInvoices.length} hóa đơn chờ từ phiên trước`,
                        'Hóa đơn chờ',
                        { duration: 3000 }
                    );
                }
            }
        });

        // Listen for payment confirmation from SepayPaymentChecker
        window.addEventListener('payment-confirmed', async (event) => {
            const confirmedInvoiceId = event.detail.invoiceId;
            console.log('💰 Received payment-confirmed event for invoice:', confirmedInvoiceId);

            // Kiểm tra nếu invoice này đang được hiển thị
            if (state.lastInvoice && state.lastInvoice.invoiceId === confirmedInvoiceId) {
                try {
                    // Fetch updated invoice data from server
                    const response = await fetch(`/pos/api/payments/${confirmedInvoiceId}`);
                    if (response.ok) {
                        const updatedInvoice = await response.json();

                        // Update state
                        state.lastInvoice.status = 'confirmed';

                        // Hiển thị popup thanh toán thành công
                        const invoiceCode = updatedInvoice.invoiceCode || confirmedInvoiceId;
                        showPaymentSuccessPopup(
                            invoiceCode,
                            updatedInvoice.payment_method || 'bank_transfer'
                        );

                        // Kiểm tra state in hóa đơn (đã lưu từ khi bấm nút thanh toán)
                        const shouldPrint = state.shouldPrintInvoice;
                        console.log('🖨️ Kiểm tra in hóa đơn chuyển khoản:', shouldPrint);
                        if (shouldPrint && state.lastPayload) {
                            renderReceipt(updatedInvoice, state.lastPayload);
                            setTimeout(() => {
                                printInvoice();
                                // Reset state sau khi in xong
                                state.shouldPrintInvoice = false;
                            }, 500);
                        }

                        console.log('✅ Updated POS UI after payment confirmation');
                        SafeToast.success('Thanh toán đã được xác nhận tự động!', 'Thanh toán thành công');
                    }
                } catch (error) {
                    console.error('❌ Error updating POS UI:', error);
                }
            }
        });

        // Không load voucher ngay khi init, chỉ load khi có sản phẩm trong giỏ hàng
        // loadVouchers();

        // Expose showPaymentSuccessPopup globally for sepay-checker.js
        window.showPaymentSuccessPopup = showPaymentSuccessPopup;

        // ===== CẢNH BÁO KHI RỜI TRANG =====
        window.addEventListener('beforeunload', (e) => {
            // Kiểm tra nếu có modal QR đang mở hoặc hóa đơn đang chờ thanh toán
            const hasQRModalOpen = document.querySelector('#sepayQRModal.show') !== null;
            const hasPendingPayment = state.lastInvoice && state.lastInvoice.paymentMethod === 'bank_transfer';

            // Kiểm tra có giỏ hàng hoặc hóa đơn đang làm không
            const hasCartItems = state.cart && state.cart.length > 0;
            const hasDrafts = state.invoiceDrafts && state.invoiceDrafts.some(d => d.cart && d.cart.length > 0);
            const hasCompletedPending = state.pendingInvoices && state.pendingInvoices.some(entry => entry.type === 'completed');

            // Kiểm tra có hóa đơn chờ (draft) không - những cái này SẼ ĐƯỢC GIỮ LẠI
            const hasDraftPending = state.pendingInvoices && state.pendingInvoices.some(entry => entry.type === 'draft');

            // Hiển thị cảnh báo nếu có dữ liệu sẽ bị mất
            const hasDataToLose = hasQRModalOpen || hasPendingPayment || hasCartItems || hasDrafts || hasCompletedPending;

            if (hasDataToLose) {
                let message = '⚠️ CẢNH BÁO:\n\n';

                if (hasCartItems || hasDrafts) {
                    message += '• Giỏ hàng và hóa đơn đang làm sẽ bị XÓA\n';
                }
                if (hasPendingPayment || hasCompletedPending) {
                    message += '• Hóa đơn chờ thanh toán sẽ bị XÓA và sản phẩm hoàn trả vào kho\n';
                }
                if (hasDraftPending) {
                    message += '\n✅ Hóa đơn chờ (đã lưu) sẽ được GIỮ LẠI\n';
                }

                message += '\nBạn có chắc chắn muốn rời trang?';

                e.preventDefault();
                e.returnValue = message;
                return message;
            }
        });

        // ===== XÓA HÓA ĐƠN KHI THỰC SỰ RỜI TRANG =====
        // Code này CHỈ chạy khi user xác nhận rời trang
        window.addEventListener('unload', () => {
            const hasPendingPayment = state.lastInvoice && state.lastInvoice.paymentMethod === 'bank_transfer';

            // Nếu có hóa đơn chờ thanh toán chuyển khoản, gọi API xóa hóa đơn và hoàn trả sản phẩm
            if (hasPendingPayment && state.lastInvoice && state.lastInvoice.invoiceId) {
                const deleteUrl = `/pos/api/invoices/${state.lastInvoice.invoiceId}/delete-on-leave`;
                navigator.sendBeacon(deleteUrl);
                console.log('🗑️ Gửi request xóa hóa đơn:', state.lastInvoice.invoiceId);
            }

            // Xóa tất cả hóa đơn completed trong pending queue (đã tạo trên server nhưng chưa thanh toán)
            const completedPending = (state.pendingInvoices || []).filter(entry => entry.type === 'completed');
            completedPending.forEach(entry => {
                if (entry.invoice && entry.invoice.invoiceId) {
                    const deleteUrl = `/pos/api/invoices/${entry.invoice.invoiceId}/delete-on-leave`;
                    navigator.sendBeacon(deleteUrl);
                    console.log('🗑️ Gửi request xóa hóa đơn pending:', entry.invoice.invoiceId);
                }
            });

            // Xóa pending invoices completed khỏi state (giữ lại draft - hóa đơn chờ do người dùng lưu)
            state.pendingInvoices = (state.pendingInvoices || []).filter(entry => entry.type === 'draft');

            // Xóa tất cả invoice drafts đang làm
            state.invoiceDrafts = [];
            state.activeInvoiceId = null;
            state.activeInvoiceLabel = '';
            state.cart = [];

            // Lưu state đã được dọn dẹp (bao gồm hóa đơn chờ draft)
            saveToLocalStorage();
        });
    };

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();

// ===== SIDEBAR TOGGLE FUNCTIONALITY =====
(() => {
    const sidebarToggle = document.getElementById('sidebarToggle');
    const sidebar = document.getElementById('posSidebar');
    const content = document.getElementById('posContent');

    if (!sidebarToggle || !sidebar || !content) return;

    // Load saved state from localStorage
    const savedState = localStorage.getItem('posSidebarCollapsed');
    if (savedState === 'true') {
        sidebar.classList.add('collapsed');
        content.classList.add('expanded');
    }

    // Toggle sidebar
    sidebarToggle.addEventListener('click', () => {
        const isCollapsed = sidebar.classList.toggle('collapsed');
        content.classList.toggle('expanded');

        // Save state
        localStorage.setItem('posSidebarCollapsed', isCollapsed);

        // On mobile, toggle show class instead
        if (window.innerWidth <= 991) {
            sidebar.classList.toggle('show');
        }
    });

    // Close sidebar on mobile when clicking outside
    document.addEventListener('click', (e) => {
        if (window.innerWidth <= 991) {
            if (!sidebar.contains(e.target) && !sidebarToggle.contains(e.target)) {
                sidebar.classList.remove('show');
            }
        }
    });

    // Handle window resize
    let resizeTimer;
    window.addEventListener('resize', () => {
        clearTimeout(resizeTimer);
        resizeTimer = setTimeout(() => {
            if (window.innerWidth > 991) {
                sidebar.classList.remove('show');
            }
        }, 250);
    });
})();

// ============= PAYMENT NOTIFICATION HANDLER =============
let paymentNotificationHandler = null;

/**
 * Subscribe to payment notifications for real-time updates
 */
function subscribeToPaymentNotification(invoiceCode) {
    if (!invoiceCode) {
        console.error('Cannot subscribe: invoiceCode is missing');
        return;
    }

    console.log('🔔 Subscribing to payment notifications for:', invoiceCode);

    // Unsubscribe previous handler if exists
    if (paymentNotificationHandler && paymentNotificationHandler.isActive()) {
        console.log('Unsubscribing previous handler...');
        paymentNotificationHandler.unsubscribe();
    }

    // Create new handler
    if (typeof PaymentNotificationHandler !== 'undefined') {
        paymentNotificationHandler = new PaymentNotificationHandler();

        // Subscribe with callbacks
        paymentNotificationHandler.subscribe(
            invoiceCode,
            (data) => {
                // Success callback
                console.log('✅ Payment notification received:', data);

                // Auto-refresh pending invoices or update UI
                if (typeof SafeToast !== 'undefined') {
                    SafeToast.success(
                        `Thanh toán thành công cho hóa đơn ${data.invoiceCode}!`,
                        'Thông báo thanh toán',
                        { duration: 5000 }
                    );
                }

                // Optionally reload invoices or update status
                setTimeout(async () => {
                    // Reload danh sách sản phẩm để cập nhật số lượng tồn kho
                    if (typeof loadProducts === 'function') {
                        const searchValue = document.getElementById('search')?.value || '';
                        await loadProducts(searchValue);
                    }

                    // Không reload toàn bộ trang - chỉ cập nhật UI
                    console.log('Products reloaded after payment confirmation');
                }, 1000);
            },
            (error) => {
                // Error callback
                console.error('❌ Payment notification error:', error);
            }
        );
    } else {
        console.error('PaymentNotificationHandler not loaded');
    }
}

// Cleanup on page unload
window.addEventListener('beforeunload', () => {
    if (paymentNotificationHandler && paymentNotificationHandler.isActive()) {
        paymentNotificationHandler.unsubscribe();
    }
});
