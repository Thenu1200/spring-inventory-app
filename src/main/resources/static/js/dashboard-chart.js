// ダッシュボード: 受注金額の推移 (bar chart).
// The server prepares the data (window.salesChartData, written by index.html); this file only draws it.
(function () {
    'use strict';

    const data = window.salesChartData;
    const canvas = document.getElementById('sales-chart');
    if (!data || !canvas || typeof Chart === 'undefined') {
        return;   // e.g. the CDN is unreachable: the summary text above the chart still shows the figures
    }

    const yen = new Intl.NumberFormat('ja-JP', { style: 'currency', currency: 'JPY' });
    const weekday = '#1f3a5f';                      // the header colour (app.css)
    const weekend = 'rgba(31, 58, 95, 0.45)';       // 土日 lighter

    new Chart(canvas, {
        type: 'bar',
        data: {
            labels: data.labels,
            datasets: [{
                label: data.amountLabel,
                data: data.amounts,
                backgroundColor: data.weekends.map(w => (w ? weekend : weekday)),
                borderRadius: 3,
                maxBarThickness: 36
            }]
        },
        options: {
            maintainAspectRatio: false,
            plugins: {
                legend: { display: false },
                tooltip: {
                    callbacks: { label: ctx => yen.format(ctx.parsed.y) }
                }
            },
            scales: {
                x: { grid: { display: false } },
                y: {
                    beginAtZero: true,
                    ticks: { callback: value => yen.format(value), precision: 0 }
                }
            }
        }
    });
})();
