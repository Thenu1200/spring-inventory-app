// 受注登録画面 (order entry screen)
//   - shipping address preview for the chosen customer
//   - add / clear rows
//   - preview of the amounts (the server recalculates them with TaxCalculator; nothing here is trusted)
//   - double-submit prevention (二重送信防止)
(function () {
    'use strict';

    const form = document.getElementById('order-form');
    const tbody = document.querySelector('#order-lines tbody');
    const yen = new Intl.NumberFormat('ja-JP', { style: 'currency', currency: 'JPY' });

    // ---------- shipping address ----------
    const customerSelect = document.getElementById('customerId');
    const shipTo = document.getElementById('ship-to');

    function showShipTo() {
        const option = customerSelect.selectedOptions[0];
        shipTo.textContent = (option && option.dataset.address) || '―';
    }

    // ---------- amounts ----------
    // Same rule as TaxCalculator: add up the amounts per tax rate,
    // then calculate the tax ONCE per rate and round down (インボイス制度)
    function recalculate() {
        const subtotalByRate = { 10: 0, 8: 0 };

        tbody.querySelectorAll('tr.order-line').forEach(function (row) {
            const option = row.querySelector('.product-select').selectedOptions[0];
            const quantity = parseInt(row.querySelector('.quantity-input').value, 10);
            const unitPriceCell = row.querySelector('.unit-price');
            const amountCell = row.querySelector('.line-amount');

            if (!option || !option.dataset.price) {
                unitPriceCell.textContent = '';
                amountCell.textContent = '';
                return;
            }
            const price = parseInt(option.dataset.price, 10);
            const rate = parseInt(option.dataset.taxRate, 10);
            unitPriceCell.textContent = yen.format(price);

            if (Number.isInteger(quantity) && quantity > 0) {
                const amount = price * quantity;
                amountCell.textContent = yen.format(amount);
                subtotalByRate[rate] += amount;
            } else {
                amountCell.textContent = '';
            }
        });

        const tax10 = Math.floor(subtotalByRate[10] * 10 / 100);
        const tax8 = Math.floor(subtotalByRate[8] * 8 / 100);
        const subtotal = subtotalByRate[10] + subtotalByRate[8];

        setText('subtotal-10', subtotalByRate[10]);
        setText('tax-10', tax10);
        setText('subtotal-8', subtotalByRate[8]);
        setText('tax-8', tax8);
        setText('subtotal', subtotal);
        setText('tax', tax10 + tax8);
        setText('total', subtotal + tax10 + tax8);
    }

    function setText(id, amount) {
        document.getElementById(id).textContent = yen.format(amount);
    }

    // ---------- rows ----------
    // A new row is a copy of the last one with the next index:
    // name="lines[4].quantity" → "lines[5].quantity", id="lines4.quantity" → "lines5.quantity".
    // Indexes must stay consecutive (0, 1, 2, ...) for Spring to bind the list.
    function addLine() {
        const rows = tbody.querySelectorAll('tr.order-line');
        const last = rows[rows.length - 1];
        const index = rows.length;
        const row = last.cloneNode(true);

        row.querySelectorAll('select, input').forEach(function (field) {
            field.name = field.name.replace(/lines\[\d+\]/, 'lines[' + index + ']');
            field.id = field.id.replace(/lines\d+/, 'lines' + index);
            field.value = '';
            field.classList.remove('is-invalid');
        });
        row.querySelectorAll('.invalid-feedback').forEach(function (e) { e.remove(); });
        row.querySelector('.line-no').textContent = index + 1;

        tbody.appendChild(row);
        recalculate();
        row.querySelector('.product-select').focus();
    }

    // Clearing (instead of deleting) keeps the indexes consecutive; blank rows are ignored by the server
    function clearLine(row) {
        row.querySelector('.product-select').value = '';
        row.querySelector('.quantity-input').value = '';
        recalculate();
    }

    // ---------- events ----------
    customerSelect.addEventListener('change', showShipTo);
    tbody.addEventListener('change', recalculate);
    tbody.addEventListener('input', recalculate);
    tbody.addEventListener('click', function (event) {
        if (event.target.classList.contains('btn-clear-line')) {
            clearLine(event.target.closest('tr'));
        }
    });
    document.getElementById('add-line').addEventListener('click', addLine);

    // 二重送信防止: a double-click must not send the order twice
    const submitButton = document.getElementById('place-order');
    const submitLabel = submitButton.textContent;
    form.addEventListener('submit', function () {
        submitButton.disabled = true;
        submitButton.textContent = submitButton.dataset.placingText;
    });
    // Coming back with the browser's Back button can restore the page with the button still disabled
    window.addEventListener('pageshow', function () {
        submitButton.disabled = false;
        submitButton.textContent = submitLabel;
    });

    // When the form is shown again after an error, the rows already have values
    showShipTo();
    recalculate();
})();
