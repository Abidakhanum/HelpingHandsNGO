// Helping Hands Foundation - JavaScript

document.addEventListener("DOMContentLoaded", function () {

    // Automatically update copyright year
    const footer = document.querySelector("footer p");

    if (footer) {
        footer.textContent =
            "© " + new Date().getFullYear() +
            " Helping Hands Foundation. All Rights Reserved.";
    }

    // Create a Back to Top button
    const topButton = document.createElement("button");

    topButton.textContent = "↑";
    topButton.title = "Back to Top";

    topButton.style.cssText = `
        position: fixed;
        bottom: 25px;
        right: 25px;
        padding: 12px 18px;
        background: #16845b;
        color: white;
        border: none;
        border-radius: 50%;
        font-size: 22px;
        cursor: pointer;
        display: none;
        z-index: 1000;
    `;

    document.body.appendChild(topButton);

    window.addEventListener("scroll", function () {
        topButton.style.display =
            window.scrollY > 300 ? "block" : "none";
    });

    topButton.addEventListener("click", function () {
        window.scrollTo({
            top: 0,
            behavior: "smooth"
        });
    });

});