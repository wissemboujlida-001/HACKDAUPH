document.addEventListener('click', event => {
    if (event.target.closest('[data-imprimer]')) window.print();
});

document.addEventListener('submit', event => {
    const question = event.submitter?.dataset.confirmer || event.target.dataset.confirmer;
    if (question && !window.confirm(question)) event.preventDefault();
});
