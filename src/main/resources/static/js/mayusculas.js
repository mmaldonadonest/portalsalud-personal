/*
 * 10-dic-2026 (usuario): todo lo que se captura en el portal se guarda en MAYUSCULAS. Hoy unos capturan en
 * minusculas y otros en mayusculas y los datos salen revueltos. Mientras se escribe (o se pega) el texto se
 * convierte; el cursor no se mueve. Lo ya guardado NO se toca (decision del usuario).
 *
 * Excepciones (usuario: «si»): login y contrasenas, correos, buscadores/filtros (no guardan nada) y las pantallas
 * de administracion (/admin...). Para excluir un campo a mano: atributo data-sin-mayus en el campo o en su contenedor.
 *
 * Escucha en fase de captura: corre ANTES de los oninput de cada campo (autoguardado del EMNI, paGuardar, etc.),
 * asi lo que guardan ya va en mayusculas.
 */
(function () {
    'use strict';

    // Pantallas de administracion: usuarios, roles, permisos, firmas, OCR, ayuda
    if (/\/admin(\/|$)/.test(window.location.pathname)) {
        return;
    }

    var TIPOS = { '': true, text: true };

    function esBuscador(el) {
        if (el.type === 'search' || el.hasAttribute('data-icd-result')) {
            return true;
        }
        var pistas = [el.id, el.name, el.getAttribute('placeholder'), el.getAttribute('oninput'), el.className].join(' ');
        return /buscar|busca |filtr|search|nssInput|IcdConsult|icd-buscar/i.test(pistas);
    }

    function aplica(el) {
        if (!el || el.readOnly || el.disabled) {
            return false;
        }
        var tag = el.tagName;
        if (tag === 'INPUT') {
            var t = (el.getAttribute('type') || '').toLowerCase();
            if (!TIPOS[t]) {
                return false; // password, email, number, date, time, hidden, url...
            }
        } else if (tag !== 'TEXTAREA') {
            return false;
        }
        if (el.closest('[data-sin-mayus]') || el.closest('form[action*="login"]')) {
            return false;
        }
        if (/user|usuario|login|correo|email|mail/i.test((el.name || '') + ' ' + (el.id || '') + ' ' + (el.autocomplete || ''))) {
            return false;
        }
        return !esBuscador(el);
    }

    document.addEventListener('input', function (e) {
        var el = e.target;
        if (e.isComposing || !aplica(el)) {
            return;
        }
        var v = el.value;
        var may = v.toLocaleUpperCase('es-MX');
        if (may === v) {
            return;
        }
        var ini = el.selectionStart;
        var fin = el.selectionEnd;
        el.value = may;
        // mismo largo en espanol: el cursor queda donde estaba
        if (ini != null && may.length === v.length) {
            try { el.setSelectionRange(ini, fin); } catch (ignorado) { /* tipos sin seleccion */ }
        }
    }, true);
})();
